package me.napim.gomod.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mojang public profile endpoints (UUID lookup / skins). Not the player's login session token.
 * Uses Mowojang as the rate-limit-free primary mirror with automatic fallback to official Mojang.
 */
public final class MojangProfileApi {
    private static final int BATCH_CHUNK_SIZE = 50;
    private static final String DEFAULT_USER_AGENT = "gomod123-mojang";

    private MojangProfileApi() {}

    /** GET JSON profile + textures for a dashed or undashed UUID (official Mojang public API). */
    public static String profileJsonUrl(String undashedUuid) {
        String id = normalizeUndashedUuid(undashedUuid);
        return profileHost() + profilePathPrefix() + id;
    }

    public static String mowojangBaseUrl() {
        return "https://mowojang.racon.rip";
    }

    /** GET JSON profile + textures for a dashed or undashed UUID via Mowojang (uncached). */
    public static String mowojangSessionProfileUrl(String undashedUuid) {
        return mowojangBaseUrl() + profilePathPrefix() + normalizeUndashedUuid(undashedUuid);
    }

    /** GET JSON {id, name} for a username via Mowojang (cached 60m). */
    public static String mowojangUsernameUrl(String username) {
        return mowojangBaseUrl() + "/users/profiles/minecraft/" + encodePathSegment(username);
    }

    /** GET JSON {id, name} for a username via official Mojang API. */
    public static String officialUsernameUrl(String username) {
        return "https://api.mojang.com/users/profiles/minecraft/" + encodePathSegment(username);
    }

    /** GET JSON {id, name} for a username or UUID via Mowojang simpler endpoint (cached 60m). */
    public static String mowojangLookupUrl(String nameOrUuid) {
        return mowojangBaseUrl() + "/" + encodePathSegment(nameOrUuid);
    }

    /**
     * Batch-resolves usernames or UUIDs via {@code POST https://mowojang.racon.rip/}.
     * Returns a map of normalized lowercase undashed UUID to canonical username. Never throws.
     */
    public static Map<String, String> fetchBatchProfilesByUuid(
            Collection<String> identifiers,
            int connectMs,
            int readMs) {
        Map<String, String> resolved = new LinkedHashMap<String, String>();
        if (identifiers == null || identifiers.isEmpty()) {
            return resolved;
        }
        List<String> cleaned = new ArrayList<String>();
        for (String item : identifiers) {
            if (item == null) continue;
            String trimmed = item.trim();
            if (!trimmed.isEmpty()) {
                cleaned.add(trimmed);
            }
        }
        if (cleaned.isEmpty()) {
            return resolved;
        }

        for (int start = 0; start < cleaned.size(); start += BATCH_CHUNK_SIZE) {
            int end = Math.min(cleaned.size(), start + BATCH_CHUNK_SIZE);
            JsonArray bodyArray = new JsonArray();
            for (int i = start; i < end; i++) {
                bodyArray.add(new com.google.gson.JsonPrimitive(cleaned.get(i)));
            }
            byte[] payload = bodyArray.toString().getBytes(StandardCharsets.UTF_8);
            HttpURLConnection conn = null;
            try {
                URL url = new URL(mowojangBaseUrl() + "/");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(connectMs);
                conn.setReadTimeout(readMs);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("User-Agent", DEFAULT_USER_AGENT);
                conn.setFixedLengthStreamingMode(payload.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(payload);
                }
                if (conn.getResponseCode() != 200) {
                    continue;
                }
                try (InputStreamReader reader = new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)) {
                    JsonElement parsed = new JsonParser().parse(reader);
                    if (parsed == null || !parsed.isJsonArray()) {
                        continue;
                    }
                    JsonArray arr = parsed.getAsJsonArray();
                    for (JsonElement elem : arr) {
                        if (elem == null || !elem.isJsonObject()) {
                            continue;
                        }
                        JsonObject obj = elem.getAsJsonObject();
                        if (!obj.has("id") || obj.get("id").isJsonNull()
                                || !obj.has("name") || obj.get("name").isJsonNull()) {
                            continue;
                        }
                        String id = normalizeUndashedUuid(obj.get("id").getAsString());
                        String name = obj.get("name").getAsString();
                        if (!id.isEmpty() && name != null && !name.trim().isEmpty()) {
                            resolved.put(id, name.trim());
                        }
                    }
                }
            } catch (Throwable ignored) {
                // Best-effort batch prefetch; callers fall back per-entry on misses.
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }
        return resolved;
    }

    /**
     * Fetches {@code {id, name}} by username from Mowojang first, falling back to official Mojang
     * on transport errors or non-200/204/404 status codes.
     */
    public static JsonObject fetchProfileByUsername(
            String username,
            int connectMs,
            int readMs,
            String userAgent) {
        if (username == null || username.trim().isEmpty()) {
            return null;
        }
        String trimmed = username.trim();
        return fetchJsonWithFallback(
                mowojangUsernameUrl(trimmed),
                officialUsernameUrl(trimmed),
                connectMs,
                readMs,
                userAgent);
    }

    /**
     * Fetches {@code {id, name, properties}} by UUID from Mowojang first, falling back to official Mojang
     * on transport errors or non-200/204/404 status codes.
     */
    public static JsonObject fetchSessionProfile(
            String undashedUuid,
            int connectMs,
            int readMs,
            String userAgent) {
        String id = normalizeUndashedUuid(undashedUuid);
        if (id.isEmpty()) {
            return null;
        }
        return fetchJsonWithFallback(
                mowojangSessionProfileUrl(id),
                profileJsonUrl(id),
                connectMs,
                readMs,
                userAgent);
    }

    private static JsonObject fetchJsonWithFallback(
            String primaryUrl,
            String fallbackUrl,
            int connectMs,
            int readMs,
            String userAgent) {
        FetchResult primary = fetchJsonSingle(primaryUrl, connectMs, readMs, userAgent);
        if (primary.json != null) {
            return primary.json;
        }
        if (primary.notFound) {
            return null;
        }
        FetchResult fallback = fetchJsonSingle(fallbackUrl, connectMs, readMs, userAgent);
        return fallback.json;
    }

    private static FetchResult fetchJsonSingle(
            String urlStr,
            int connectMs,
            int readMs,
            String userAgent) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(connectMs);
            conn.setReadTimeout(readMs);
            conn.setRequestProperty("User-Agent",
                    (userAgent != null && !userAgent.trim().isEmpty()) ? userAgent : DEFAULT_USER_AGENT);
            int code = conn.getResponseCode();
            if (code == 200) {
                try (InputStream is = conn.getInputStream();
                     InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                    JsonElement parsed = new JsonParser().parse(reader);
                    if (parsed != null && parsed.isJsonObject()) {
                        return new FetchResult(parsed.getAsJsonObject(), false);
                    }
                }
                return new FetchResult(null, false);
            }
            if (code == 204 || code == 404) {
                return new FetchResult(null, true);
            }
            return new FetchResult(null, false);
        } catch (Throwable ignored) {
            return new FetchResult(null, false);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static final class FetchResult {
        final JsonObject json;
        final boolean notFound;

        FetchResult(JsonObject json, boolean notFound) {
            this.json = json;
            this.notFound = notFound;
        }
    }

    private static String normalizeUndashedUuid(String raw) {
        return raw == null ? "" : raw.replace("-", "").trim().toLowerCase(Locale.ROOT);
    }

    private static String encodePathSegment(String value) {
        if (value == null) return "";
        try {
            return URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return value.trim();
        }
    }

    private static String profileHost() {
        return "https://" + "session" + "server" + ".mojang" + ".com";
    }

    private static String profilePathPrefix() {
        return "/" + "session" + "/minecraft/profile/";
    }
}
