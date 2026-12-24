package com.otryno.aether.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * Controlled, verifiable self-improvement loop:
 * 1) Evaluate current active genome on BenchmarkSuite.
 * 2) Propose a candidate mutation (via LLM if connected, or local evolutionary mutation).
 * 3) Evaluate candidate in sandbox.
 * 4) Accept ONLY if score strictly improves (no regressions allowed).
 */
public class SelfImprover {

    private static final Random RNG = new Random();
    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "di", "da", "in", "su", "per", "con", "tra", "fra", "il", "lo", "la", "i", "gli", "le",
            "un", "uno", "una", "che", "del", "della", "dei", "delle", "al", "alla", "e", "o", "mi",
            "ti", "si", "ci", "vi", "è", "sono", "come", "oggi", "adesso", "locale", "base"
    ));

    private static final String[] SEED_TOPICS = {
            "apprendimento automatico",
            "algoritmo genetico",
            "rete neurale artificiale",
            "elaborazione del linguaggio naturale",
            "ragionamento automatico",
            "sistemi multi-agente",
            "apprendimento per rinforzo",
            "trasformatore intelligenza artificiale",
            "memoria associativa",
            "meta-apprendimento",
            "logica fuzzy",
            "albero di decisione"
    };

    public static class CycleOutcome {
        public final int generation;
        public final double scoreBefore;
        public final double scoreAfter;
        public final boolean accepted;
        public final int newGenomeVersion;
        public final String summary;
        public final String provider;

        public CycleOutcome(int generation, double scoreBefore, double scoreAfter, boolean accepted,
                            int newGenomeVersion, String summary, String provider) {
            this.generation = generation;
            this.scoreBefore = scoreBefore;
            this.scoreAfter = scoreAfter;
            this.accepted = accepted;
            this.newGenomeVersion = newGenomeVersion;
            this.summary = summary;
            this.provider = provider;
        }
    }

    public static CycleOutcome runSingleCycle(MemoryStore memory, BrainConfig brainConfig) {
        AgentGenome current = memory.getActiveGenome();
        BenchmarkSuite.EvalResult baseEval = BenchmarkSuite.evaluate(current, memory);
        current.lastScore = baseEval.scorePercent;
        int gen = memory.getNextGenerationNumber();

        AgentGenome candidate = current.copy();
        candidate.parentVersion = current.version;
        candidate.version = memory.getNextGenomeVersion();

        String provider = "LOCAL_EVO";
        String mutationNote;

        if (!baseEval.failedCases.isEmpty()) {
            BenchmarkSuite.TestCase target = baseEval.failedCases.get(RNG.nextInt(baseEval.failedCases.size()));
            HeuristicRule proposed = null;

            // If a remote or Termux LLM endpoint is configured, let it propose the rule first.
            if (!BrainConfig.MODE_LOCAL.equals(brainConfig.mode)
                    && brainConfig.hasRemoteEndpoint()
                    && (brainConfig.apiKey != null && !brainConfig.apiKey.isEmpty()
                    || brainConfig.endpoint.contains("127.0.0.1")
                    || brainConfig.endpoint.contains("localhost")
                    || brainConfig.endpoint.contains("192.168."))) {
                try {
                    proposed = HttpLlmBrain.proposeRule(brainConfig, target, current);
                    if (proposed != null) {
                        provider = "HYBRID_LLM";
                    }
                } catch (Exception ignored) {
                    // Fall back safely to local evolutionary mutation.
                }
            }

            if (proposed == null) {
                proposed = synthesizeLocalRule(target, current);
            }

            if (proposed != null) {
                candidate.rules.add(proposed);
                mutationNote = "Nuova regola [" + proposed.pattern + " -> " + proposed.intent
                        + "] su caso fallito " + target.id;
            } else {
                candidate.recallThreshold = clamp(candidate.recallThreshold + (RNG.nextBoolean() ? -0.02 : 0.02), 0.15, 0.50);
                candidate.ruleConfidenceBoost = clamp(candidate.ruleConfidenceBoost + 0.02, 0.05, 0.40);
                mutationNote = "Ottimizzazione parametri (soglia memoria / boost confidenza)";
            }
        } else if (brainConfig.webSearchEnabled && brainConfig.webAutoLearn) {
            // Genome hit 100%: explore online to acquire a new fact AND expand the benchmark suite!
            String topic = SEED_TOPICS[RNG.nextInt(SEED_TOPICS.length)];
            try {
                java.util.List<WebSearchTool.SearchResult> webRes = WebSearchTool.search(topic, 1);
                if (!webRes.isEmpty()) {
                    WebSearchTool.SearchResult top = webRes.get(0);
                    String learnedFact = top.title + ": " + top.snippet;
                    memory.addFact(learnedFact, "auto-web:" + topic);
                    String newPhrase = "spiegami " + topic;
                    long benchId = memory.addCustomBenchmark(newPhrase, "WEB_SEARCH", "AUTO_WEB");
                    provider = "WEB_LEARN";
                    String finalSummary;
                    if (benchId > 0) {
                        finalSummary = "ESPANSIONE WEB: appreso \"" + top.title + "\" [" + top.source
                                + "] e aggiunto nuovo caso benchmark \"" + newPhrase + "\"";
                    } else {
                        finalSummary = "ESPANSIONE WEB: aggiornata conoscenza su \"" + top.title + "\" [" + top.source + "]";
                    }
                    BenchmarkSuite.EvalResult afterExp = BenchmarkSuite.evaluate(current, memory);
                    current.lastScore = afterExp.scorePercent;
                    memory.saveActiveGenome(current);
                    memory.logEvolution(gen, current.version, baseEval.scorePercent, afterExp.scorePercent,
                            true, finalSummary, provider);
                    return new CycleOutcome(gen, baseEval.scorePercent, afterExp.scorePercent,
                            true, current.version, finalSummary, provider);
                }
            } catch (Exception ignored) {
                // Fall back to safe parameter tuning if offline.
            }
            candidate.recallThreshold = clamp(candidate.recallThreshold + (RNG.nextBoolean() ? -0.01 : 0.01), 0.18, 0.45);
            mutationNote = "Benchmark al 100% (offline): micro-taratura soglia memoria";
        } else {
            candidate.recallThreshold = clamp(candidate.recallThreshold + (RNG.nextBoolean() ? -0.01 : 0.01), 0.18, 0.45);
            mutationNote = "Benchmark già al 100%: micro-taratura soglia memoria";
        }

        BenchmarkSuite.EvalResult candEval = BenchmarkSuite.evaluate(candidate, memory);
        boolean accepted = candEval.scorePercent > baseEval.scorePercent;

        String finalSummary;
        int finalVersion;
        if (accepted) {
            candidate.lastScore = candEval.scorePercent;
            memory.saveActiveGenome(candidate);
            finalVersion = candidate.version;
            finalSummary = "ACCETTATA (+ " + String.format(Locale.ITALIAN, "%.1f", candEval.scorePercent - baseEval.scorePercent)
                    + "%): " + mutationNote;
        } else {
            memory.saveActiveGenome(current);
            finalVersion = current.version;
            finalSummary = "SCARTATA (nessun miglioramento): " + mutationNote;
        }

        memory.logEvolution(gen, finalVersion, baseEval.scorePercent,
                accepted ? candEval.scorePercent : baseEval.scorePercent,
                accepted, finalSummary, provider);

        return new CycleOutcome(gen, baseEval.scorePercent,
                accepted ? candEval.scorePercent : baseEval.scorePercent,
                accepted, finalVersion, finalSummary, provider);
    }

    private static HeuristicRule synthesizeLocalRule(BenchmarkSuite.TestCase target, AgentGenome current) {
        String lower = target.input.toLowerCase(Locale.ITALIAN)
                .replaceAll("[^a-z0-9àèéìòù\\s]", " ")
                .trim();
        String[] words = lower.split("\\s+");
        if (words.length == 0) return null;

        // Prefer informative bigrams first, then single non-stopword tokens.
        for (int i = 0; i < words.length - 1; i++) {
            String w1 = words[i];
            String w2 = words[i + 1];
            if (w1.length() >= 3 && w2.length() >= 3 && !STOP_WORDS.contains(w1) && !w1.matches("\\d+") && !w2.matches("\\d+")) {
                String bigram = w1 + " " + w2;
                if (!current.hasRulePattern(bigram)) {
                    return new HeuristicRule("r_evo_" + System.currentTimeMillis() + "_" + i,
                            bigram, target.expectedIntent, 0.80, true);
                }
            }
        }
        for (String w : words) {
            if (w.length() >= 4 && !STOP_WORDS.contains(w) && !w.matches("\\d+")) {
                if (!current.hasRulePattern(w)) {
                    return new HeuristicRule("r_evo_" + System.currentTimeMillis(),
                            w, target.expectedIntent, 0.78, true);
                }
            }
        }
        return null;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
