package com.otryno.aether.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Device-local configuration for hybrid brain routing. API keys stay strictly on device.
 */
public class BrainConfig {
    public static final String MODE_LOCAL = "LOCAL";
    public static final String MODE_HYBRID = "HYBRID";
    public static final String MODE_API = "API";

    private static final String PREFS = "aether_brain_config";
    private static final String KEY_MODE = "mode";
    private static final String KEY_ENDPOINT = "endpoint";
    private static final String KEY_MODEL = "model";
    private static final String KEY_API_KEY = "api_key";
    private static final String KEY_WEB_SEARCH = "web_search_enabled";
    private static final String KEY_WEB_AUTO_LEARN = "web_auto_learn";

    public String mode;
    public String endpoint;
    public String model;
    public String apiKey;
    public boolean webSearchEnabled;
    public boolean webAutoLearn;

    public BrainConfig(String mode, String endpoint, String model, String apiKey) {
        this(mode, endpoint, model, apiKey, true, true);
    }

    public BrainConfig(String mode, String endpoint, String model, String apiKey,
                       boolean webSearchEnabled, boolean webAutoLearn) {
        this.mode = mode;
        this.endpoint = endpoint;
        this.model = model;
        this.apiKey = apiKey;
        this.webSearchEnabled = webSearchEnabled;
        this.webAutoLearn = webAutoLearn;
    }

    public boolean hasRemoteEndpoint() {
        return endpoint != null && endpoint.trim().startsWith("http")
                && model != null && !model.trim().isEmpty();
    }

    public static BrainConfig load(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return new BrainConfig(
                sp.getString(KEY_MODE, MODE_HYBRID),
                sp.getString(KEY_ENDPOINT, "https://openrouter.ai/api/v1/chat/completions"),
                sp.getString(KEY_MODEL, "google/gemini-2.0-flash-001"),
                sp.getString(KEY_API_KEY, ""),
                sp.getBoolean(KEY_WEB_SEARCH, true),
                sp.getBoolean(KEY_WEB_AUTO_LEARN, true)
        );
    }

    public void save(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit()
                .putString(KEY_MODE, mode)
                .putString(KEY_ENDPOINT, endpoint == null ? "" : endpoint.trim())
                .putString(KEY_MODEL, model == null ? "" : model.trim())
                .putString(KEY_API_KEY, apiKey == null ? "" : apiKey.trim())
                .putBoolean(KEY_WEB_SEARCH, webSearchEnabled)
                .putBoolean(KEY_WEB_AUTO_LEARN, webAutoLearn)
                .apply();
    }
}
