package com.agent;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * HTTP client that talks to the LiteLLM proxy's OpenAI-compatible
 * /chat/completions endpoint.
 *
 * LiteLLM proxy default: http://localhost:4000
 * Configure via env vars LITELLM_BASE_URL, LITELLM_API_KEY, LITELLM_MODEL,
 * LITELLM_API_VERSION, and LITELLM_TENANT_ID.
 */
public class LiteLLMClient {

    // ── Configuration (override with environment variables) ─────────────────
    private static final String DEFAULT_BASE_URL = "http://localhost:4000";
    private static final String DEFAULT_MODEL    = "llama3.2";
    private static final int    REQUEST_TIMEOUT  = 120;   // seconds

    private final String       baseUrl;
    private final String       apiKey;
    private final String       model;
    private final String       apiVersion;  // optional; null means omit from request
    private final String       tenantId;    // optional; enables gateway URL routing
    private final HttpClient   httpClient;
    private final ObjectMapper mapper;

    // ── Constructors ─────────────────────────────────────────────────────────

    /**
     * Convenience no-arg constructor: values come from env vars or built-in defaults.
     */
    public LiteLLMClient() {
        this(null, null, null, null, null);
    }

    /**
     * Full constructor that accepts CLI/programmatic overrides.
     * For each parameter: non-blank override wins, then env var, then built-in default.
     *
     * @param baseUrlOverride    overrides LITELLM_BASE_URL    (pass null to use env/default)
     * @param apiKeyOverride     overrides LITELLM_API_KEY     (pass null to use env/default)
     * @param modelOverride      overrides LITELLM_MODEL       (pass null to use env/default)
     * @param apiVersionOverride overrides LITELLM_API_VERSION (pass null to omit the field)
     * @param tenantIdOverride   overrides LITELLM_TENANT_ID   (pass null to use standard URL)
     */
    public LiteLLMClient(String baseUrlOverride, String apiKeyOverride, String modelOverride,
                         String apiVersionOverride, String tenantIdOverride) {
        this.baseUrl    = resolveConfig("LITELLM_BASE_URL",    baseUrlOverride,    DEFAULT_BASE_URL);
        this.apiKey     = resolveConfig("LITELLM_API_KEY",     apiKeyOverride,     "sk-placeholder");
        this.model      = resolveConfig("LITELLM_MODEL",       modelOverride,      DEFAULT_MODEL);
        String resolvedVersion = resolveConfig("LITELLM_API_VERSION", apiVersionOverride, null);
        this.apiVersion = (resolvedVersion != null && !resolvedVersion.isBlank()) ? resolvedVersion : null;
        String resolvedTenant = resolveConfig("LITELLM_TENANT_ID", tenantIdOverride, null);
        this.tenantId   = (resolvedTenant != null && !resolvedTenant.isBlank()) ? resolvedTenant : null;

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .build();

        this.mapper = new ObjectMapper();
    }

    // ── Public API ───────────────────────────────────────────────────────────

    /**
     * Sends the full conversation history to the LiteLLM proxy and returns
     * the assistant's reply text.
     *
     * @param messages ordered list of {role, content} maps
     * @return assistant reply string
     */
    public String chat(List<Map<String, String>> messages) throws IOException, InterruptedException {
        String requestBody = buildRequestBody(messages);
        boolean isAzure    = model.startsWith("azure/");

        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create(buildChatUrl()))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .timeout(Duration.ofSeconds(REQUEST_TIMEOUT));

        if (isAzure) {
            requestBuilder.header("api-key", apiKey);
        } else {
            requestBuilder.header("Authorization", "Bearer " + apiKey);
        }

        HttpResponse<String> response = httpClient.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new IOException(
                "LiteLLM proxy returned HTTP " + response.statusCode() +
                ": " + response.body()
            );
        }

        return parseAssistantContent(response.body());
    }

    public String getModel() {
        return model;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    /**
     * Builds the chat completions URL.
     * Gateway:  {baseUrl}/llm/api/v1/internal/agent/{tenantId}/proxy/v1/chat/completions
     * Azure:    {baseUrl}/openai/deployments/{deployment}/chat/completions?api-version=...
     * Default:  {baseUrl}/v1/chat/completions
     */
    private String buildChatUrl() {
        String base = baseUrl.replaceAll("/+$", "");
        if (tenantId != null) {
            return base + "/llm/api/v1/internal/agent/" + tenantId + "/proxy/v1/chat/completions";
        }
        if (model.startsWith("azure/")) {
            String deployment = URLEncoder.encode(
                model.substring("azure/".length()), StandardCharsets.UTF_8);
            String url = base + "/openai/deployments/" + deployment + "/chat/completions";
            if (apiVersion != null) {
                url += "?api-version=" + URLEncoder.encode(apiVersion, StandardCharsets.UTF_8);
            }
            return url;
        }
        return base + "/v1/chat/completions";
    }

    private String buildRequestBody(List<Map<String, String>> messages) throws IOException {
        // For Azure the deployment name is already in the URL; send the bare name in body
        String modelName = model.startsWith("azure/") ? model.substring("azure/".length()) : model;
        Map<String, Object> body = new HashMap<>();
        body.put("model",       modelName);
        body.put("messages",    messages);
        body.put("temperature", 0.7);
        body.put("stream",      false);
        // api_version goes in query string for Azure; include in body only for non-Azure
        if (apiVersion != null && !model.startsWith("azure/")) {
            body.put("api_version", apiVersion);
        }
        return mapper.writeValueAsString(body);
    }

    private String parseAssistantContent(String responseBody) throws IOException {
        ChatCompletionResponse response = mapper.readValue(responseBody, ChatCompletionResponse.class);

        if (response.choices == null || response.choices.isEmpty()) {
            throw new IOException("Empty choices in LiteLLM response: " + responseBody);
        }

        return response.choices.get(0).message.content.strip();
    }

    public String getApiVersion() {
        return apiVersion;
    }

    public String getTenantId() {
        return tenantId;
    }
    private static String resolveConfig(String envName, String override, String defaultValue) {
        if (override != null && !override.isBlank()) return override;
        String env = System.getenv(envName);
        return (env != null && !env.isBlank()) ? env : defaultValue;
    }

    // ── Response POJOs ───────────────────────────────────────────────────────

    @JsonIgnoreProperties(ignoreUnknown = true)
    private static class ChatCompletionResponse {
        public List<Choice> choices;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private static class Choice {
        public Message message;
        @JsonProperty("finish_reason")
        public String finishReason;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private static class Message {
        public String role;
        public String content;
    }
}
