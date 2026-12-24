package com.otryno.aether.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Sandboxed, measurable benchmark suite used to verify whether a candidate AgentGenome
 * actually improves intent routing, tool selection, and reasoning parameters without regressions.
 */
public class BenchmarkSuite {

    public static class TestCase {
        public final String id;
        public final String input;
        public final String expectedIntent;

        public TestCase(String id, String input, String expectedIntent) {
            this.id = id;
            this.input = input;
            this.expectedIntent = expectedIntent;
        }
    }

    public static class EvalResult {
        public final double scorePercent;
        public final int passed;
        public final int total;
        public final List<TestCase> failedCases;

        public EvalResult(double scorePercent, int passed, int total, List<TestCase> failedCases) {
            this.scorePercent = scorePercent;
            this.passed = passed;
            this.total = total;
            this.failedCases = failedCases;
        }
    }

    private static final List<TestCase> CASES = Arrays.asList(
            new TestCase("math_01", "calcola 12 * 8", "MATH"),
            new TestCase("math_02", "quanto fa 25 + 17", "MATH"),
            new TestCase("math_03", "risolvi (10 + 5) * 3", "MATH"),
            new TestCase("math_04", "somma 140 e 60", "MATH"),
            new TestCase("mem_save_01", "ricorda che mi piace il caffè espresso", "SAVE_MEMORY"),
            new TestCase("mem_save_02", "memorizza che il mio obiettivo è imparare Rust", "SAVE_MEMORY"),
            new TestCase("mem_save_03", "tieni a mente che preferisco risposte brevi", "SAVE_MEMORY"),
            new TestCase("mem_save_04", "salva nota progetto mobile autonomo", "SAVE_MEMORY"),
            new TestCase("mem_rec_01", "cosa ricordi del mio progetto", "RECALL_MEMORY"),
            new TestCase("mem_rec_02", "cerca in memoria rust", "RECALL_MEMORY"),
            new TestCase("mem_rec_03", "dimmi cosa sai su caffè", "RECALL_MEMORY"),
            new TestCase("plan_01", "crea un piano per studiare android", "PLAN"),
            new TestCase("plan_02", "scomponi obiettivo app offline in passi", "PLAN"),
            new TestCase("plan_03", "organizza i prossimi step per la v0.2", "PLAN"),
            new TestCase("time_01", "che ora è adesso", "TIME"),
            new TestCase("time_02", "che giorno è oggi", "TIME"),
            new TestCase("evo_01", "migliorati con un ciclo di test", "EVOLVE"),
            new TestCase("evo_02", "avvia evoluzione del genoma", "EVOLVE"),
            new TestCase("evo_03", "esegui benchmark locale", "EVOLVE"),
            new TestCase("chat_01", "ciao come stai oggi", "CHAT")
    );

    public static EvalResult evaluate(AgentGenome genome) {
        int passed = 0;
        List<TestCase> failed = new ArrayList<>();
        for (TestCase tc : CASES) {
            String predicted = LocalRuleBrain.classifyIntent(tc.input, genome);
            if (tc.expectedIntent.equals(predicted)) {
                passed++;
            } else {
                failed.add(tc);
            }
        }
        double score = CASES.isEmpty() ? 0.0 : (100.0 * passed / CASES.size());
        return new EvalResult(score, passed, CASES.size(), failed);
    }

    public static List<TestCase> getCases() {
        return CASES;
    }
}
