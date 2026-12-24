package com.otryno.aether.core;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Persistent SQLite memory for facts, conversation episodes, versioned genomes, and evolution logs.
 */
public class MemoryStore extends SQLiteOpenHelper {
    private static final String DB_NAME = "aether_agent.db";
    private static final int DB_VERSION = 2;

    public static class CustomBenchmark {
        public long id;
        public String input;
        public String expectedIntent;
        public String origin;
        public long createdAt;

        public CustomBenchmark(long id, String input, String expectedIntent, String origin, long createdAt) {
            this.id = id;
            this.input = input;
            this.expectedIntent = expectedIntent;
            this.origin = origin;
            this.createdAt = createdAt;
        }
    }

    public static class Fact {
        public long id;
        public String text;
        public String tags;
        public long createdAt;

        public Fact(long id, String text, String tags, long createdAt) {
            this.id = id;
            this.text = text;
            this.tags = tags;
            this.createdAt = createdAt;
        }
    }

    public static class Episode {
        public long id;
        public String role;
        public String content;
        public String source;
        public long createdAt;

        public Episode(long id, String role, String content, String source, long createdAt) {
            this.id = id;
            this.role = role;
            this.content = content;
            this.source = source;
            this.createdAt = createdAt;
        }
    }

    public static class EvolutionRecord {
        public int generation;
        public int genomeVersion;
        public double scoreBefore;
        public double scoreAfter;
        public boolean accepted;
        public String summary;
        public String provider;
        public long createdAt;

        public EvolutionRecord(int generation, int genomeVersion, double scoreBefore, double scoreAfter,
                               boolean accepted, String summary, String provider, long createdAt) {
            this.generation = generation;
            this.genomeVersion = genomeVersion;
            this.scoreBefore = scoreBefore;
            this.scoreAfter = scoreAfter;
            this.accepted = accepted;
            this.summary = summary;
            this.provider = provider;
            this.createdAt = createdAt;
        }
    }

    public MemoryStore(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS facts ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "text TEXT NOT NULL, "
                + "tags TEXT DEFAULT '', "
                + "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE IF NOT EXISTS episodes ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "role TEXT NOT NULL, "
                + "content TEXT NOT NULL, "
                + "source TEXT DEFAULT 'LOCAL', "
                + "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE IF NOT EXISTS genomes ("
                + "version INTEGER PRIMARY KEY, "
                + "parent_version INTEGER NOT NULL, "
                + "score REAL NOT NULL, "
                + "active INTEGER NOT NULL DEFAULT 0, "
                + "json TEXT NOT NULL, "
                + "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE IF NOT EXISTS evolution_log ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "generation INTEGER NOT NULL, "
                + "genome_version INTEGER NOT NULL, "
                + "score_before REAL NOT NULL, "
                + "score_after REAL NOT NULL, "
                + "accepted INTEGER NOT NULL, "
                + "summary TEXT NOT NULL, "
                + "provider TEXT NOT NULL, "
                + "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE IF NOT EXISTS custom_benchmarks ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "input TEXT NOT NULL UNIQUE, "
                + "expected_intent TEXT NOT NULL, "
                + "origin TEXT DEFAULT 'USER', "
                + "created_at INTEGER NOT NULL)");

        try {
            AgentGenome def = AgentGenome.createDefault();
            ContentValues cv = new ContentValues();
            cv.put("version", def.version);
            cv.put("parent_version", def.parentVersion);
            cv.put("score", 0.0);
            cv.put("active", 1);
            cv.put("json", def.toJson().toString());
            cv.put("created_at", System.currentTimeMillis());
            db.insert("genomes", null, cv);
        } catch (JSONException ignored) {
        }
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("CREATE TABLE IF NOT EXISTS custom_benchmarks ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "input TEXT NOT NULL UNIQUE, "
                    + "expected_intent TEXT NOT NULL, "
                    + "origin TEXT DEFAULT 'USER', "
                    + "created_at INTEGER NOT NULL)");
        }
    }

    public long addCustomBenchmark(String input, String expectedIntent, String origin) {
        if (input == null || input.trim().isEmpty() || expectedIntent == null || expectedIntent.trim().isEmpty()) {
            return -1;
        }
        ContentValues cv = new ContentValues();
        cv.put("input", input.trim());
        cv.put("expected_intent", expectedIntent.trim().toUpperCase());
        cv.put("origin", origin == null ? "USER" : origin);
        cv.put("created_at", System.currentTimeMillis());
        return getWritableDatabase().insertWithOnConflict("custom_benchmarks", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
    }

    public List<CustomBenchmark> getCustomBenchmarks() {
        List<CustomBenchmark> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, input, expected_intent, origin, created_at FROM custom_benchmarks ORDER BY id DESC", null)) {
            while (c.moveToNext()) {
                out.add(new CustomBenchmark(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4)));
            }
        }
        return out;
    }

    public void deleteCustomBenchmark(long id) {
        getWritableDatabase().delete("custom_benchmarks", "id = ?", new String[]{String.valueOf(id)});
    }

    public long addFact(String text, String tags) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("text", text.trim());
        cv.put("tags", tags == null ? "" : tags.trim());
        cv.put("created_at", System.currentTimeMillis());
        return db.insert("facts", null, cv);
    }

    public List<Fact> getAllFacts() {
        List<Fact> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT id, text, tags, created_at FROM facts ORDER BY id DESC", null)) {
            while (c.moveToNext()) {
                out.add(new Fact(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)));
            }
        }
        return out;
    }

    public void deleteFact(long id) {
        getWritableDatabase().delete("facts", "id = ?", new String[]{String.valueOf(id)});
    }

    public List<Fact> searchFacts(String query, double threshold, int maxResults) {
        List<Fact> all = getAllFacts();
        Set<String> qTokens = tokenize(query);
        if (qTokens.isEmpty()) {
            return Collections.emptyList();
        }
        List<ScoredFact> scored = new ArrayList<>();
        for (Fact f : all) {
            Set<String> fTokens = tokenize(f.text + " " + f.tags);
            double sim = overlapScore(qTokens, fTokens);
            if (sim >= threshold) {
                scored.add(new ScoredFact(f, sim));
            }
        }
        Collections.sort(scored, new Comparator<ScoredFact>() {
            @Override
            public int compare(ScoredFact a, ScoredFact b) {
                return Double.compare(b.score, a.score);
            }
        });
        List<Fact> out = new ArrayList<>();
        for (int i = 0; i < Math.min(maxResults, scored.size()); i++) {
            out.add(scored.get(i).fact);
        }
        return out;
    }

    private static class ScoredFact {
        Fact fact;
        double score;

        ScoredFact(Fact fact, double score) {
            this.fact = fact;
            this.score = score;
        }
    }

    public static Set<String> tokenize(String text) {
        Set<String> stop = new HashSet<>(Arrays.asList(
                "il", "lo", "la", "i", "gli", "le", "un", "uno", "una", "di", "a", "da", "in",
                "con", "su", "per", "tra", "fra", "e", "o", "che", "mi", "ti", "si", "ci", "vi",
                "cosa", "quale", "quali", "ricorda", "ricordi", "sai", "dimmi", "è", "sono"
        ));
        Set<String> tokens = new HashSet<>();
        if (text == null) return tokens;
        String clean = text.toLowerCase().replaceAll("[^a-z0-9àèéìòù]", " ");
        for (String w : clean.split("\\s+")) {
            if (w.length() >= 2 && !stop.contains(w)) {
                tokens.add(w);
            }
        }
        return tokens;
    }

    private static double overlapScore(Set<String> query, Set<String> doc) {
        if (query.isEmpty() || doc.isEmpty()) return 0.0;
        int hits = 0;
        for (String t : query) {
            if (doc.contains(t)) hits++;
        }
        return (double) hits / (double) query.size();
    }

    public void addEpisode(String role, String content, String source) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("role", role);
        cv.put("content", content);
        cv.put("source", source == null ? "LOCAL" : source);
        cv.put("created_at", System.currentTimeMillis());
        db.insert("episodes", null, cv);
    }

    public List<Episode> getRecentEpisodes(int limit) {
        List<Episode> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT id, role, content, source, created_at FROM episodes ORDER BY id DESC LIMIT ?",
                new String[]{String.valueOf(limit)})) {
            while (c.moveToNext()) {
                out.add(new Episode(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4)));
            }
        }
        Collections.reverse(out);
        return out;
    }

    public void clearChat() {
        getWritableDatabase().delete("episodes", null, null);
    }

    public void clearFacts() {
        getWritableDatabase().delete("facts", null, null);
    }

    public AgentGenome getActiveGenome() {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT json FROM genomes WHERE active = 1 ORDER BY version DESC LIMIT 1", null)) {
            if (c.moveToFirst()) {
                return AgentGenome.fromJson(new JSONObject(c.getString(0)));
            }
        } catch (Exception ignored) {
        }
        return AgentGenome.createDefault();
    }

    public int getNextGenomeVersion() {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT MAX(version) FROM genomes", null)) {
            if (c.moveToFirst()) {
                return c.getInt(0) + 1;
            }
        }
        return 2;
    }

    public int getNextGenerationNumber() {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT MAX(generation) FROM evolution_log", null)) {
            if (c.moveToFirst()) {
                return c.getInt(0) + 1;
            }
        }
        return 1;
    }

    public void saveActiveGenome(AgentGenome genome) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues deactivate = new ContentValues();
            deactivate.put("active", 0);
            db.update("genomes", deactivate, null, null);

            ContentValues cv = new ContentValues();
            cv.put("version", genome.version);
            cv.put("parent_version", genome.parentVersion);
            cv.put("score", genome.lastScore);
            cv.put("active", 1);
            cv.put("json", genome.toJson().toString());
            cv.put("created_at", System.currentTimeMillis());
            db.insertWithOnConflict("genomes", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
            db.setTransactionSuccessful();
        } catch (JSONException ignored) {
        } finally {
            db.endTransaction();
        }
    }

    public boolean rollbackToVersion(int version) {
        SQLiteDatabase db = getWritableDatabase();
        try (Cursor c = db.rawQuery("SELECT version FROM genomes WHERE version = ?", new String[]{String.valueOf(version)})) {
            if (!c.moveToFirst()) return false;
        }
        db.beginTransaction();
        try {
            ContentValues deactivate = new ContentValues();
            deactivate.put("active", 0);
            db.update("genomes", deactivate, null, null);

            ContentValues activate = new ContentValues();
            activate.put("active", 1);
            db.update("genomes", activate, "version = ?", new String[]{String.valueOf(version)});
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    public List<Integer> getAvailableGenomeVersions() {
        List<Integer> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT version FROM genomes ORDER BY version DESC", null)) {
            while (c.moveToNext()) out.add(c.getInt(0));
        }
        return out;
    }

    public void logEvolution(int generation, int genomeVersion, double before, double after,
                             boolean accepted, String summary, String provider) {
        ContentValues cv = new ContentValues();
        cv.put("generation", generation);
        cv.put("genome_version", genomeVersion);
        cv.put("score_before", before);
        cv.put("score_after", after);
        cv.put("accepted", accepted ? 1 : 0);
        cv.put("summary", summary);
        cv.put("provider", provider);
        cv.put("created_at", System.currentTimeMillis());
        getWritableDatabase().insert("evolution_log", null, cv);
    }

    public List<EvolutionRecord> getEvolutionHistory(int limit) {
        List<EvolutionRecord> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT generation, genome_version, score_before, score_after, accepted, summary, provider, created_at "
                        + "FROM evolution_log ORDER BY id DESC LIMIT ?",
                new String[]{String.valueOf(limit)})) {
            while (c.moveToNext()) {
                out.add(new EvolutionRecord(
                        c.getInt(0), c.getInt(1), c.getDouble(2), c.getDouble(3),
                        c.getInt(4) == 1, c.getString(5), c.getString(6), c.getLong(7)));
            }
        }
        return out;
    }

    public String exportAsJson() throws JSONException {
        JSONObject root = new JSONObject();
        root.put("exportedAt", System.currentTimeMillis());
        root.put("activeGenome", getActiveGenome().toJson());

        JSONArray factsArr = new JSONArray();
        for (Fact f : getAllFacts()) {
            JSONObject fo = new JSONObject();
            fo.put("id", f.id);
            fo.put("text", f.text);
            fo.put("tags", f.tags);
            fo.put("createdAt", f.createdAt);
            factsArr.put(fo);
        }
        root.put("facts", factsArr);

        JSONArray evoArr = new JSONArray();
        for (EvolutionRecord e : getEvolutionHistory(50)) {
            JSONObject eo = new JSONObject();
            eo.put("generation", e.generation);
            eo.put("genomeVersion", e.genomeVersion);
            eo.put("scoreBefore", e.scoreBefore);
            eo.put("scoreAfter", e.scoreAfter);
            eo.put("accepted", e.accepted);
            eo.put("summary", e.summary);
            eo.put("provider", e.provider);
            evoArr.put(eo);
        }
        root.put("evolutionLog", evoArr);

        JSONArray cbArr = new JSONArray();
        for (CustomBenchmark cb : getCustomBenchmarks()) {
            JSONObject cbo = new JSONObject();
            cbo.put("id", cb.id);
            cbo.put("input", cb.input);
            cbo.put("expectedIntent", cb.expectedIntent);
            cbo.put("origin", cb.origin);
            cbArr.put(cbo);
        }
        root.put("customBenchmarks", cbArr);
        return root.toString(2);
    }
}
