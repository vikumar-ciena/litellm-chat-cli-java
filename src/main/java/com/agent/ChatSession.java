package com.agent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages the multi-turn conversation history sent to the LLM.
 *
 * Keeps a system prompt plus all user / assistant turns so the LLM has
 * full context on each request.  Optionally caps history length to avoid
 * exceeding model context windows.
 */
public class ChatSession {

    private static final int DEFAULT_MAX_TURNS = 40;   // user+assistant pairs

    private final List<Map<String, String>> messages  = new ArrayList<>();
    private final int                       maxTurns;

    // ── Constructor ──────────────────────────────────────────────────────────

    public ChatSession(String systemPrompt, int maxTurns) {
        this.maxTurns = maxTurns;
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(message("system", systemPrompt));
        }
    }

    public ChatSession(String systemPrompt) {
        this(systemPrompt, DEFAULT_MAX_TURNS);
    }

    // ── Public API ───────────────────────────────────────────────────────────

    /** Append a user message to the history. */
    public void addUserMessage(String content) {
        trimIfNeeded();
        messages.add(message("user", content));
    }

    /** Append an assistant message to the history. */
    public void addAssistantMessage(String content) {
        messages.add(message("assistant", content));
    }

    /** Returns an unmodifiable view of the current message history. */
    public List<Map<String, String>> getMessages() {
        return Collections.unmodifiableList(messages);
    }

    /** Removes all user/assistant turns but keeps the system prompt. */
    public void clear() {
        messages.removeIf(m -> !"system".equals(m.get("role")));
    }

    /** Number of user/assistant turns (system message not counted). */
    public int turnCount() {
        return (int) messages.stream()
                             .filter(m -> !"system".equals(m.get("role")))
                             .count();
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    /**
     * Drops the oldest user+assistant pair when the history exceeds the limit.
     * Always preserves the system prompt at index 0.
     */
    private void trimIfNeeded() {
        while (turnCount() >= maxTurns * 2) {
            int start = messages.get(0).get("role").equals("system") ? 1 : 0;
            // Remove one user and one assistant message (oldest pair)
            if (start < messages.size()) messages.remove(start);
            if (start < messages.size()) messages.remove(start);
        }
    }

    private static Map<String, String> message(String role, String content) {
        Map<String, String> m = new HashMap<>();
        m.put("role",    role);
        m.put("content", content);
        return m;
    }
}
