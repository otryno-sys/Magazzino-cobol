package com.otryno.aether.core;

import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Fully offline rule-based reasoning engine with persistent memory retrieval and built-in tools.
 */
public class LocalRuleBrain {

    public static class Response {
        public final String text;
        public final String intent;
        public final String source;
        public final int memoryHits;

        public Response(String text, String intent, String source, int memoryHits) {
            this.text = text;
            this.intent = intent;
            this.source = source;
            this.memoryHits = memoryHits;
        }
    }

    public static String classifyIntent(String input, AgentGenome genome) {
        if (input == null || input.trim().isEmpty()) return "CHAT";
        String lower = input.toLowerCase(Locale.ITALIAN).trim();

        String bestIntent = "CHAT";
        double bestScore = 0.0;

        for (HeuristicRule rule : genome.rules) {
            if (!rule.active) continue;
            String pattern = rule.pattern.toLowerCase(Locale.ITALIAN).trim();
            if (pattern.isEmpty()) continue;
            if (lower.contains(pattern)) {
                double score = rule.confidence + genome.ruleConfidenceBoost;
                if ("MATH".equals(rule.intent)) score *= (0.7 + genome.mathPriorityWeight);
                if ("SAVE_MEMORY".equals(rule.intent) || "RECALL_MEMORY".equals(rule.intent)) {
                    score *= (0.7 + genome.memoryPriorityWeight);
                }
                if ("PLAN".equals(rule.intent)) score *= (0.7 + genome.planningPriorityWeight);
                if ("WEB_SEARCH".equals(rule.intent)) score *= (0.7 + genome.webSearchPriorityWeight);
                if (score > bestScore) {
                    bestScore = score;
                    bestIntent = rule.intent;
                }
            }
        }
        return bestIntent;
    }

    public static Response respond(String userInput, AgentGenome genome, MemoryStore memory) {
        return respond(userInput, genome, memory, null);
    }

    public static Response respond(String userInput, AgentGenome genome, MemoryStore memory, BrainConfig config) {
        String trimmed = userInput.trim();
        String lower = trimmed.toLowerCase(Locale.ITALIAN);
        boolean webEnabled = config == null || config.webSearchEnabled;

        if (lower.equals("/help")) {
            return new Response(
                    "Comandi rapidi:\n"
                            + "• /web <tema> — ricerca online (Wikipedia / DuckDuckGo)\n"
                            + "• /learn <tema> — cerca online e salva in memoria SQLite\n"
                            + "• /addbench <INTENT> | <frase> — aggiunge un caso al benchmark\n"
                            + "• ricorda che <fatto>  — salva in memoria SQLite\n"
                            + "• cosa ricordi di <tema> — cerca in memoria\n"
                            + "• calcola (12+8)*3     — calcolo locale\n"
                            + "• piano per <obiettivo> — scomposizione in passi\n"
                            + "• /bench — esegue il benchmark sul genoma attivo\n"
                            + "• /stats — statistiche memoria ed evoluzione\n"
                            + "• /help — mostra questa guida",
                    "HELP", "LOCAL", 0
            );
        }

        if (lower.equals("/bench")) {
            BenchmarkSuite.EvalResult r = BenchmarkSuite.evaluate(genome, memory);
            return new Response(
                    String.format(Locale.ITALIAN,
                            "Benchmark genoma v%d: %.1f%% (%d/%d casi superati, %d falliti, %d custom).",
                            genome.version, r.scorePercent, r.passed, r.total,
                            r.failedCases.size(), memory.getCustomBenchmarks().size()),
                    "EVOLVE", "LOCAL", 0
            );
        }

        if (lower.equals("/stats")) {
            int facts = memory.getAllFacts().size();
            int gens = memory.getEvolutionHistory(200).size();
            int customBench = memory.getCustomBenchmarks().size();
            int rules = genome.rules.size();
            return new Response(
                    String.format(Locale.ITALIAN,
                            "Stato Aether:\n• Genoma attivo: v%d (ultimo score %.1f%%)\n• Regole euristiche: %d\n• Fatti in memoria: %d\n• Benchmark custom: %d\n• Cicli evoluzione registrati: %d\n• Ricerca online: %s",
                            genome.version, genome.lastScore, rules, facts, customBench, gens,
                            webEnabled ? "ATTIVA" : "OFF"),
                    "STATS", "LOCAL", facts
            );
        }

        if (lower.startsWith("/addbench ")) {
            String body = trimmed.substring(10).trim();
            int sep = body.indexOf('|');
            if (sep <= 0 || sep >= body.length() - 1) {
                return new Response(
                        "Formato: /addbench INTENT | frase di esempio\n"
                                + "Intent validi: MATH, SAVE_MEMORY, RECALL_MEMORY, PLAN, TIME, EVOLVE, WEB_SEARCH, CHAT",
                        "HELP", "LOCAL", 0
                );
            }
            String intentName = body.substring(0, sep).trim().toUpperCase(Locale.ITALIAN);
            String phrase = body.substring(sep + 1).trim();
            long id = memory.addCustomBenchmark(phrase, intentName, "USER");
            if (id > 0) {
                return new Response(
                        "Nuovo caso benchmark aggiunto (#" + id + "): [" + intentName + "] \"" + phrase + "\"\n"
                                + "Ora vai in 'Evoluzione' per testare e migliorare il genoma!",
                        "EVOLVE", "LOCAL", 1
                );
            }
            return new Response("Questo caso è già presente nel benchmark.", "EVOLVE", "LOCAL", 0);
        }

        if (lower.startsWith("/learn ")) {
            if (!webEnabled) {
                return new Response("La ricerca online è disattivata. Attivala nella scheda 'Cervello'.", "WEB_SEARCH", "LOCAL", 0);
            }
            String topic = WebSearchTool.cleanQuery(trimmed);
            List<WebSearchTool.SearchResult> results = WebSearchTool.search(topic, 2);
            if (results.isEmpty()) {
                return new Response("Nessun risultato trovato online per \"" + topic + "\".", "WEB_SEARCH", "WEB", 0);
            }
            WebSearchTool.SearchResult top = results.get(0);
            String factText = top.title + ": " + top.snippet;
            memory.addFact(factText, "web:" + topic);
            return new Response(
                    "Appreso dal web e salvato in memoria [" + top.source + "]:\n• " + factText
                            + (top.url != null && !top.url.isEmpty() ? "\nFonte: " + top.url : ""),
                    "WEB_SEARCH", "WEB_LEARN", 1
            );
        }

        if (lower.startsWith("/web ")) {
            if (!webEnabled) {
                return new Response("La ricerca online è disattivata. Attivala nella scheda 'Cervello'.", "WEB_SEARCH", "LOCAL", 0);
            }
            String topic = WebSearchTool.cleanQuery(trimmed);
            List<WebSearchTool.SearchResult> results = WebSearchTool.search(topic, 3);
            return new Response(WebSearchTool.formatResults(topic, results), "WEB_SEARCH", "WEB", 0);
        }

        String intent = classifyIntent(trimmed, genome);

        if ("WEB_SEARCH".equals(intent)) {
            if (!webEnabled) {
                return new Response("Ho riconosciuto una ricerca online, ma l'opzione è disattivata in 'Cervello'.", intent, "LOCAL", 0);
            }
            String topic = WebSearchTool.cleanQuery(trimmed);
            List<WebSearchTool.SearchResult> results = WebSearchTool.search(topic, 3);
            if (!results.isEmpty()) {
                return new Response(WebSearchTool.formatResults(topic, results), intent, "WEB", 0);
            }
            return new Response("Nessun risultato trovato online per \"" + topic + "\".", intent, "WEB", 0);
        }

        if ("MATH".equals(intent)) {
            String mathInput = trimmed.replaceAll("(?i)\\be\\b", "+");
            Double result = SafeMathEvaluator.tryEvaluate(mathInput);
            if (result != null) {
                DecimalFormat df = new DecimalFormat("0.######");
                return new Response("Risultato (tool locale): " + df.format(result), intent, "LOCAL", 0);
            }
            return new Response(
                    "Ho riconosciuto una richiesta matematica, ma non ho trovato un'espressione numerica valida. Esempio: calcola (12 + 8) * 3",
                    intent, "LOCAL", 0
            );
        }

        if ("SAVE_MEMORY".equals(intent)) {
            String fact = trimmed
                    .replaceFirst("(?i)^(ricorda che|memorizza che|tieni a mente che|salva nota|ricorda)\\s*", "")
                    .trim();
            if (fact.isEmpty()) fact = trimmed;
            memory.addFact(fact, "utente");
            return new Response("Salvato in memoria persistente: \"" + fact + "\"", intent, "LOCAL", 1);
        }

        if ("RECALL_MEMORY".equals(intent)) {
            List<MemoryStore.Fact> hits = memory.searchFacts(trimmed, genome.recallThreshold, 4);
            if (hits.isEmpty()) {
                return new Response(
                        "Non ho trovato fatti pertinenti in memoria per questa domanda (soglia "
                                + String.format(Locale.ITALIAN, "%.2f", genome.recallThreshold) + ").",
                        intent, "LOCAL", 0
                );
            }
            StringBuilder sb = new StringBuilder("Dalla mia memoria:\n");
            for (MemoryStore.Fact f : hits) {
                sb.append("• ").append(f.text).append("\n");
            }
            return new Response(sb.toString().trim(), intent, "LOCAL", hits.size());
        }

        if ("TIME".equals(intent)) {
            SimpleDateFormat sdf = new SimpleDateFormat("EEEE dd MMMM yyyy, HH:mm", Locale.ITALIAN);
            return new Response("Adesso sul dispositivo: " + sdf.format(new Date()), intent, "LOCAL", 0);
        }

        if ("PLAN".equals(intent)) {
            String goal = trimmed
                    .replaceFirst("(?i)^(crea un piano per|piano per|scomponi obiettivo|organizza i prossimi step per|piano)\\s*", "")
                    .trim();
            if (goal.isEmpty()) goal = "il tuo obiettivo";
            return new Response(
                    "Piano operativo base per \"" + goal + "\":\n"
                            + "1. Definisci il criterio misurabile di successo.\n"
                            + "2. Dividi il lavoro in 3 micro-attività completabili da smartphone.\n"
                            + "3. Salva i vincoli importanti in memoria con \"ricorda che...\".\n"
                            + "4. Esegui un test reale e registra il feedback.\n"
                            + "5. Se colleghi un LLM in 'Cervello', posso generare un piano ancora più dettagliato.",
                    intent, "LOCAL", 0
            );
        }

        if ("EVOLVE".equals(intent)) {
            return new Response(
                    "Per avviare un ciclo di auto-miglioramento controllato vai nella scheda 'Evoluzione' e premi 'Avvia ciclo (1 gen)' oppure 'Evolvi 5 gen'.",
                    intent, "LOCAL", 0
            );
        }

        // General local fallback enriched with any relevant facts in SQLite memory.
        List<MemoryStore.Fact> context = memory.searchFacts(trimmed, genome.recallThreshold, 2);
        if (!context.isEmpty()) {
            StringBuilder sb = new StringBuilder("Modalità locale (offline). Collegando il contesto in memoria:\n");
            for (MemoryStore.Fact f : context) {
                sb.append("• ").append(f.text).append("\n");
            }
            sb.append("\nUsa /help per i comandi locali o collega un'API/server nella scheda 'Cervello' per ragionamento conversazionale completo.");
            return new Response(sb.toString(), intent, "LOCAL", context.size());
        }

        return new Response(
                "Ricevuto in modalità locale (genoma v" + genome.version + "). "
                        + "Posso memorizzare fatti, calcolare espressioni, creare piani base e auto-migliorare le mie regole nella scheda 'Evoluzione'. "
                        + "Collega un endpoint nella scheda 'Cervello' per la modalità ibrida LLM. (/help)",
                intent, "LOCAL", 0
        );
    }
}
