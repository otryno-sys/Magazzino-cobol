package com.otryno.aether.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Zero-API-key web search tool using public Wikipedia (IT/EN) and DuckDuckGo Instant Answer APIs.
 */
public class WebSearchTool {

    public static class SearchResult {
        public final String title;
        public final String snippet;
        public final String url;
        public final String source;

        public SearchResult(String title, String snippet, String url, String source) {
            this.title = title;
            this.snippet = snippet;
            this.url = url;
            this.source = source;
        }
    }

    public static List<SearchResult> search(String rawQuery, int maxResults) {
        List<SearchResult> results = new ArrayList<>();
        String query = cleanQuery(rawQuery);
        if (query.isEmpty()) return results;

        // 1) Try Italian Wikipedia search + summary
        try {
            results.addAll(searchWikipedia("it", query, maxResults));
        } catch (Exception ignored) {
        }

        // 2) If few results, try DuckDuckGo Instant Answer
        if (results.size() < maxResults) {
            try {
                SearchResult ddg = searchDuckDuckGo(query);
                if (ddg != null) {
                    results.add(ddg);
                }
            } catch (Exception ignored) {
            }
        }

        // 3) Fallback to English Wikipedia if still empty
        if (results.isEmpty()) {
            try {
                results.addAll(searchWikipedia("en", query, maxResults));
            } catch (Exception ignored) {
            }
        }

        if (results.size() > maxResults) {
            return new ArrayList<>(results.subList(0, maxResults));
        }
        return results;
    }

    public static String cleanQuery(String raw) {
        if (raw == null) return "";
        String q = raw.trim()
                .replaceFirst("(?i)^(/web|/learn|cerca online|cerca sul web|cerca informazioni su|cerca|informazioni su|dimmi cos'è|cos'è|cosa significa|chi è|spiegami)\\s+", "")
                .replaceAll("[?!]+$", "")
                .trim();
        return q;
    }

    private static List<SearchResult> searchWikipedia(String lang, String query, int limit) throws Exception {
        List<SearchResult> out = new ArrayList<>();
        String enc = URLEncoder.encode(query, "UTF-8");
        String apiUrl = "https://" + lang + ".wikipedia.org/w/api.php?action=query&list=search&srsearch="
                + enc + "&srlimit=" + Math.max(1, limit) + "&utf8=1&format=json";
        String body = httpGet(apiUrl);
        JSONObject root = new JSONObject(body);
        JSONObject queryObj = root.optJSONObject("query");
        if (queryObj == null) return out;
        JSONArray searchArr = queryObj.optJSONArray("search");
        if (searchArr == null) return out;

        for (int i = 0; i < searchArr.length(); i++) {
            JSONObject item = searchArr.getJSONObject(i);
            String title = item.optString("title", "").trim();
            String rawSnippet = item.optString("snippet", "")
                    .replaceAll("<[^>]+>", "")
                    .replace("&quot;", "\"")
                    .replace("&#039;", "'")
                    .replace("&amp;", "&")
                    .trim();
            if (title.isEmpty()) continue;

            // Fetch richer summary for the first match when possible.
            String finalSnippet = rawSnippet;
            String pageUrl = "https://" + lang + ".wikipedia.org/wiki/"
                    + URLEncoder.encode(title.replace(' ', '_'), "UTF-8");
            if (i == 0) {
                try {
                    String sumUrl = "https://" + lang + ".wikipedia.org/api/rest_v1/page/summary/"
                            + URLEncoder.encode(title.replace(' ', '_'), "UTF-8");
                    JSONObject sumObj = new JSONObject(httpGet(sumUrl));
                    String extract = sumObj.optString("extract", "").trim();
                    if (!extract.isEmpty()) {
                        finalSnippet = truncate(extract, 320);
                    }
                    JSONObject contentUrls = sumObj.optJSONObject("content_urls");
                    if (contentUrls != null) {
                        JSONObject desktop = contentUrls.optJSONObject("desktop");
                        if (desktop != null) {
                            pageUrl = desktop.optString("page", pageUrl);
                        }
                    }
                } catch (Exception ignored) {
                }
            }
            out.add(new SearchResult(title, truncate(finalSnippet, 320), pageUrl,
                    "Wikipedia-" + lang.toUpperCase()));
        }
        return out;
    }

    private static SearchResult searchDuckDuckGo(String query) throws Exception {
        String enc = URLEncoder.encode(query, "UTF-8");
        String url = "https://api.duckduckgo.com/?q=" + enc + "&format=json&no_html=1&skip_disambig=1";
        JSONObject obj = new JSONObject(httpGet(url));
        String abs = obj.optString("AbstractText", "").trim();
        String heading = obj.optString("Heading", query).trim();
        String absUrl = obj.optString("AbstractURL", "").trim();
        if (!abs.isEmpty()) {
            return new SearchResult(heading.isEmpty() ? query : heading, truncate(abs, 320),
                    absUrl, "DuckDuckGo");
        }
        return null;
    }

    private static String httpGet(String urlStr) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(12000);
        conn.setRequestProperty("User-Agent", "AetherAgentAndroid/0.2 (educational-prototype)");
        conn.setRequestProperty("Accept", "application/json");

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
            throw new RuntimeException("HTTP " + code);
        }
        return sb.toString();
    }

    public static String formatResults(String query, List<SearchResult> results) {
        if (results.isEmpty()) {
            return "Nessun risultato trovato online per \"" + query + "\".";
        }
        StringBuilder sb = new StringBuilder("Risultati online per \"" + query + "\":\n\n");
        for (int i = 0; i < results.size(); i++) {
            SearchResult r = results.get(i);
            sb.append(i + 1).append(". ").append(r.title)
                    .append(" [").append(r.source).append("]\n")
                    .append(r.snippet).append("\n");
            if (r.url != null && !r.url.isEmpty()) {
                sb.append("   ").append(r.url).append("\n");
            }
            sb.append("\n");
        }
        return sb.toString().trim();
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max - 3).trim() + "...";
    }
}
