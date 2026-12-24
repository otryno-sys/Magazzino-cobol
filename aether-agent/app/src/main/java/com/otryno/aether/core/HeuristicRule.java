package com.otryno.aether.core;

import org.json.JSONException;
import org.json.JSONObject;

public class HeuristicRule {
    public String id;
    public String pattern;
    public String intent;
    public double confidence;
    public boolean active;

    public HeuristicRule(String id, String pattern, String intent, double confidence, boolean active) {
        this.id = id;
        this.pattern = pattern;
        this.intent = intent;
        this.confidence = confidence;
        this.active = active;
    }

    public HeuristicRule copy() {
        return new HeuristicRule(id, pattern, intent, confidence, active);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("pattern", pattern);
        obj.put("intent", intent);
        obj.put("confidence", confidence);
        obj.put("active", active);
        return obj;
    }

    public static HeuristicRule fromJson(JSONObject obj) throws JSONException {
        return new HeuristicRule(
                obj.getString("id"),
                obj.getString("pattern"),
                obj.getString("intent"),
                obj.optDouble("confidence", 0.5),
                obj.optBoolean("active", true)
        );
    }
}
