package com.agent;

import org.jline.reader.EndOfFileException;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.reader.UserInterruptException;
import org.jline.reader.History;
import org.jline.reader.impl.history.DefaultHistory;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Entry point for the Java AI Agent CLI.
 *
 * Usage:
 *   java -jar litellm-chat-cli-java-1.0.0.jar [options] [system-prompt]
 *
 * Options (override env vars and built-in defaults):
 *   --url         <url>      LiteLLM proxy base URL  (env: LITELLM_BASE_URL,     default: http://localhost:4000)
 *   --key         <key>      API key for the proxy   (env: LITELLM_API_KEY,      default: sk-placeholder)
 *   --model       <model>    Model name              (env: LITELLM_MODEL,        default: llama3.2)
 *   --api-version <version>  API version             (env: LITELLM_API_VERSION,  default: none)
 *   --tenant-id   <id>       Tenant ID for gateway   (env: LITELLM_TENANT_ID,    default: none)
 *
 * Remaining positional arguments are joined as the system prompt.
 *
 * Special commands (type at the prompt):
 *   /clear    – Clear conversation history (keeps system prompt)
 *   /history  – Show turn count
 *   /model    – Show current model name
 *   /help     – Show available commands
 *   /exit     – Quit
 */
public class Main {

    private static final String ANSI_RESET  = "\u001B[0m";
    private static final String ANSI_BOLD   = "\u001B[1m";
    private static final String ANSI_CYAN   = "\u001B[36m";
    private static final String ANSI_GREEN  = "\u001B[32m";
    private static final String ANSI_YELLOW = "\u001B[33m";
    private static final String ANSI_RED    = "\u001B[31m";
    private static final String ANSI_GRAY   = "\u001B[90m";

    private static final String DEFAULT_SYSTEM_PROMPT =
        "You are a helpful, concise AI assistant. " +
        "Answer clearly and honestly. If you don't know something, say so.";

    public static void main(String[] args) throws IOException {
        String baseUrlOverride    = null;
        String apiKeyOverride      = null;
        String modelOverride       = null;
        String apiVersionOverride  = null;
        String tenantIdOverride    = null;
        List<String> positional = new ArrayList<>();

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--help", "-h"    -> { printHelp(); return; }
                case "--url"           -> { if (++i < args.length) baseUrlOverride    = args[i]; }
                case "--key"           -> { if (++i < args.length) apiKeyOverride     = args[i]; }
                case "--model"         -> { if (++i < args.length) modelOverride      = args[i]; }
                case "--api-version"   -> { if (++i < args.length) apiVersionOverride = args[i]; }
                case "--tenant-id"     -> { if (++i < args.length) tenantIdOverride   = args[i]; }
                default                -> positional.add(args[i]);
            }
        }

        String systemPrompt = positional.isEmpty()
            ? DEFAULT_SYSTEM_PROMPT
            : String.join(" ", positional);

        LiteLLMClient client  = new LiteLLMClient(baseUrlOverride, apiKeyOverride, modelOverride, apiVersionOverride, tenantIdOverride);
        ChatSession   session = new ChatSession(systemPrompt);

        Terminal terminal = TerminalBuilder.builder()
                .system(true)
                .build();

        History history = new DefaultHistory();

        LineReader reader = LineReaderBuilder.builder()
                .terminal(terminal)
                .history(history)
                .variable(LineReader.HISTORY_SIZE, 200)
                .build();

        printBanner(client);

        while (true) {
            String input;
            try {
                input = reader.readLine(ANSI_CYAN + ANSI_BOLD + "You> " + ANSI_RESET).strip();
            } catch (UserInterruptException | EndOfFileException e) {
                printGoodbye();
                break;
            }

            if (input.isBlank()) {
                continue;
            }

            // ── Built-in commands ────────────────────────────────────────────
            switch (input.toLowerCase()) {
                case "/exit", "/quit", "exit", "quit" -> {
                    printGoodbye();
                    return;
                }
                case "/clear" -> {
                    session.clear();
                    System.out.println(ANSI_YELLOW + "Conversation history cleared." + ANSI_RESET);
                    continue;
                }
                case "/history" -> {
                    System.out.printf(ANSI_GRAY + "Turn count: %d%n" + ANSI_RESET, session.turnCount() / 2);
                    continue;
                }
                case "/model" -> {
                    System.out.println(ANSI_GRAY + "Model       : " + client.getModel()      + ANSI_RESET);
                    System.out.println(ANSI_GRAY + "Proxy       : " + client.getBaseUrl()   + ANSI_RESET);
                    if (client.getApiVersion() != null)
                        System.out.println(ANSI_GRAY + "API version : " + client.getApiVersion() + ANSI_RESET);
                    if (client.getTenantId() != null)
                        System.out.println(ANSI_GRAY + "Tenant ID   : " + client.getTenantId()   + ANSI_RESET);
                    continue;
                }
                case "/help" -> {
                    printHelp();
                    continue;
                }
                default -> { /* fall through to LLM call */ }
            }

            // ── Send to LiteLLM ──────────────────────────────────────────────
            session.addUserMessage(input);
            System.out.print(ANSI_GREEN + ANSI_BOLD + "Agent> " + ANSI_RESET);
            System.out.flush();

            try {
                String reply = client.chat(session.getMessages());
                session.addAssistantMessage(reply);
                System.out.println(reply);
            } catch (IOException | InterruptedException e) {
                System.out.println(ANSI_RED + "Error: " + e.getMessage() + ANSI_RESET);
                // Remove the user message that failed so history stays consistent
                session.clear();
                session.addUserMessage(""); // won't be added — clear resets
            }

            System.out.println();
        }
    }

    // ── Print helpers ────────────────────────────────────────────────────────

    private static void printBanner(LiteLLMClient client) {
        System.out.println(ANSI_CYAN + ANSI_BOLD);
        System.out.println("╔══════════════════════════════════════╗");
        System.out.println("║         Java AI Agent  v1.0          ║");
        System.out.println("║    Powered by LiteLLM proxy          ║");
        System.out.println("╚══════════════════════════════════════╝");
        System.out.println(ANSI_RESET);
        System.out.println(ANSI_GRAY + "Proxy : " + client.getBaseUrl() + ANSI_RESET);
        System.out.println(ANSI_GRAY + "Model : " + client.getModel()   + ANSI_RESET);
        if (client.getApiVersion() != null)
            System.out.println(ANSI_GRAY + "API version : " + client.getApiVersion() + ANSI_RESET);
        if (client.getTenantId() != null)
            System.out.println(ANSI_GRAY + "Tenant ID   : " + client.getTenantId()   + ANSI_RESET);
        System.out.println(ANSI_GRAY + "Type /help for commands, /exit to quit." + ANSI_RESET);
        System.out.println();
    }

    private static void printHelp() {
        System.out.println(ANSI_YELLOW);
        System.out.println("Available commands:");
        System.out.println("  /clear    – Clear conversation history");
        System.out.println("  /history  – Show current turn count");
        System.out.println("  /model    – Show model and proxy info");
        System.out.println("  /help     – Show this message");
        System.out.println("  /exit     – Quit the agent");
        System.out.println();
        System.out.println("Startup flags (override env vars / defaults):");
        System.out.println("  --url         <url>      LiteLLM proxy URL  (env: LITELLM_BASE_URL)");
        System.out.println("  --key         <key>      API key            (env: LITELLM_API_KEY)");
        System.out.println("  --model       <model>    Model name         (env: LITELLM_MODEL)");
        System.out.println("  --api-version <version>  API version        (env: LITELLM_API_VERSION)");
        System.out.println("  --tenant-id   <id>       Gateway tenant ID  (env: LITELLM_TENANT_ID)");
        System.out.println(ANSI_RESET);
    }

    private static void printGoodbye() {
        System.out.println(ANSI_CYAN + "\nGoodbye!" + ANSI_RESET);
    }
}
