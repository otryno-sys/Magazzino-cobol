package com.otryno.aether.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Lightweight OpenAI-compatible HTTP client (works with OpenRouter, OpenAI, Groq,
 * Gemini OpenAI-compat, Ollama, or llama.cpp server running on Termux/LAN).
 */
public class HttpLlmBrain {

    public static String chat(BrainConfig cfg, String systemPrompt, List<MemoryStore.Fact> relevantFacts,
                              String userMessage) throws Exception {
        StringBuilder sys = new StringBuilder(systemPrompt == null ? "" : systemPrompt);
        if (relevantFacts != null && !relevantFacts.isEmpty()) {
            sys.append("\n\nMemoria rilevante:\n");
            for (MemoryStore.Fact f : relevantFacts) {
                sys.append("- ").append(f.text).append("\n");
            }
        }

        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", sys.toString()));
        messages.put(new JSONObject().put("role", "user").put("content", userMessage));

        return postCompletion(cfg, messages, 0.4);
    }

    /**
     * Asks the connected LLM to propose a single new HeuristicRule for a failed benchmark case.
     */
    public static HeuristicRule proposeRule(BrainConfig cfg, BenchmarkSuite.TestCase failedCase,
                                            AgentGenome current) throws Exception {
        String prompt = "Stai ottimizzando un classificatore di intenti italiano.\n"
                + "Input fallito: \"" + failedCase.input + "\"\n"
                + "Intent atteso: " + failedCase.expectedIntent + "\n"
                + "Restituisci SOLO una breve sottostringa in minuscolo (1-3 parole) presente nell'input "
                + "che identifichi bene l'intent, senza virgolette né spiegazioni.";

        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system")
                .put("content", "Rispondi solo con la frase chiave richiesta, nessuna punteggiatura extra."));
        messages.put(new JSONObject().put("role", "user").put("content", prompt));

        String reply = postCompletion(cfg, messages, 0.1).trim().toLowerCase()
                .replaceAll("[\"'`.,;:]", "");
        if (reply.isEmpty() || reply.length() > 36 || !failedCase.input.toLowerCase().contains(reply)) {
            return null;
        }
        if (current.hasRulePattern(reply)) {
            return null;
        }
        return new HeuristicRule(
                "r_llm_" + System.currentTimeMillis(),
                reply,
                failedCase.expectedIntent,
                0.85,
                true
        );
    }

    private static String postCompletion(BrainConfig cfg, JSONArray messages, double temperature) throws Exception {
        URL url = new URL(cfg.endpoint.trim());
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(25000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        if (cfg.apiKey != null && !cfg.apiKey.trim().isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + cfg.apiKey.trim());
        }

        JSONObject body = new JSONObject();
        body.put("model", cfg.model.trim());
        body.put("temperature", temperature);
        body.put("messages", messages);

        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload);
        }

        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                }
            }
        }
        if (code < 200 || code >= 300) {
            throw new RuntimeException("HTTP " + code + ": " + sb.toString());
        }

        JSONObject resp = new JSONObject(sb.toString());
        JSONArray choices = resp.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new RuntimeException("Risposta LLM vuota");
        }
        return choices.getJSONObject(0).getJSONObject("message").getString("content").trim();
    }
}
