package com.otryno.aether.core;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Versioned, evolvable configuration of the local agent ("genome").
 * Changes are only accepted after passing sandboxed BenchmarkSuite evaluation.
 */
public class AgentGenome {
    public int version;
    public int parentVersion;
    public double recallThreshold;
    public double ruleConfidenceBoost;
    public double mathPriorityWeight;
    public double memoryPriorityWeight;
    public double planningPriorityWeight;
    public double webSearchPriorityWeight;
    public String systemPrompt;
    public List<HeuristicRule> rules;
    public double lastScore;

    public AgentGenome() {
        this.version = 1;
        this.parentVersion = 0;
        this.recallThreshold = 0.28;
        this.ruleConfidenceBoost = 0.15;
        this.mathPriorityWeight = 0.55;
        this.memoryPriorityWeight = 0.50;
        this.planningPriorityWeight = 0.45;
        this.webSearchPriorityWeight = 0.55;
        this.systemPrompt = "Sei Aether, un agente sperimentale locale su smartphone. "
                + "Rispondi in italiano in modo chiaro, conciso e basato sui fatti in memoria. "
                + "Se un compito richiede più passi, scomponilo in azioni verificabili.";
        this.rules = new ArrayList<>();
        this.lastScore = 0.0;
    }

    public static AgentGenome createDefault() {
        AgentGenome g = new AgentGenome();
        // Deliberately basic initial rules so self-improvement cycles can discover real gains.
        g.rules.add(new HeuristicRule("r_calc_basic", "calcola", "MATH", 0.70, true));
        g.rules.add(new HeuristicRule("r_mem_save_basic", "ricorda che", "SAVE_MEMORY", 0.75, true));
        g.rules.add(new HeuristicRule("r_mem_recall_basic", "cosa ricordi", "RECALL_MEMORY", 0.65, true));
        g.rules.add(new HeuristicRule("r_plan_basic", "piano", "PLAN", 0.60, true));
        g.rules.add(new HeuristicRule("r_time_basic", "che ora", "TIME", 0.80, true));
        g.rules.add(new HeuristicRule("r_self_basic", "migliorati", "EVOLVE", 0.70, true));
        g.rules.add(new HeuristicRule("r_web_basic", "cerca online", "WEB_SEARCH", 0.78, true));
        return g;
    }

    public AgentGenome copy() {
        AgentGenome c = new AgentGenome();
        c.version = this.version;
        c.parentVersion = this.parentVersion;
        c.recallThreshold = this.recallThreshold;
        c.ruleConfidenceBoost = this.ruleConfidenceBoost;
        c.mathPriorityWeight = this.mathPriorityWeight;
        c.memoryPriorityWeight = this.memoryPriorityWeight;
        c.planningPriorityWeight = this.planningPriorityWeight;
        c.webSearchPriorityWeight = this.webSearchPriorityWeight;
        c.systemPrompt = this.systemPrompt;
        c.lastScore = this.lastScore;
        c.rules = new ArrayList<>();
        for (HeuristicRule r : this.rules) {
            c.rules.add(r.copy());
        }
        return c;
    }

    public boolean hasRulePattern(String pattern) {
        String p = pattern.toLowerCase().trim();
        for (HeuristicRule r : rules) {
            if (r.active && r.pattern.toLowerCase().trim().equals(p)) {
                return true;
            }
        }
        return false;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("version", version);
        obj.put("parentVersion", parentVersion);
        obj.put("recallThreshold", recallThreshold);
        obj.put("ruleConfidenceBoost", ruleConfidenceBoost);
        obj.put("mathPriorityWeight", mathPriorityWeight);
        obj.put("memoryPriorityWeight", memoryPriorityWeight);
        obj.put("planningPriorityWeight", planningPriorityWeight);
        obj.put("webSearchPriorityWeight", webSearchPriorityWeight);
        obj.put("systemPrompt", systemPrompt);
        obj.put("lastScore", lastScore);
        JSONArray arr = new JSONArray();
        for (HeuristicRule r : rules) {
            arr.put(r.toJson());
        }
        obj.put("rules", arr);
        return obj;
    }

    public static AgentGenome fromJson(JSONObject obj) throws JSONException {
        AgentGenome g = new AgentGenome();
        g.version = obj.optInt("version", 1);
        g.parentVersion = obj.optInt("parentVersion", 0);
        g.recallThreshold = obj.optDouble("recallThreshold", 0.28);
        g.ruleConfidenceBoost = obj.optDouble("ruleConfidenceBoost", 0.15);
        g.mathPriorityWeight = obj.optDouble("mathPriorityWeight", 0.55);
        g.memoryPriorityWeight = obj.optDouble("memoryPriorityWeight", 0.50);
        g.planningPriorityWeight = obj.optDouble("planningPriorityWeight", 0.45);
        g.webSearchPriorityWeight = obj.optDouble("webSearchPriorityWeight", 0.55);
        g.systemPrompt = obj.optString("systemPrompt", g.systemPrompt);
        g.lastScore = obj.optDouble("lastScore", 0.0);
        g.rules = new ArrayList<>();
        JSONArray arr = obj.optJSONArray("rules");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                g.rules.add(HeuristicRule.fromJson(arr.getJSONObject(i)));
            }
        }
        return g;
    }
}
