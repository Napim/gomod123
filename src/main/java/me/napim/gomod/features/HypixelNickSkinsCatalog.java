package me.napim.gomod.features;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Catalog of Hypixel MVP++ {@code /nick} skins loaded from {@code /assets/gomod123/hypixel_nick_skins.json}.
 */
public final class HypixelNickSkinsCatalog {

    private static final String RESOURCE_PATH = "/assets/gomod123/hypixel_nick_skins.json";
    private static final String TEXTURE_URL_PREFIX = "http://textures.minecraft.net/texture/";

    private static volatile List<Entry> entriesCache;
    private static volatile Map<String, Entry> byNameLowerCache;
    private static volatile Map<String, Entry> byHashLowerCache;

    private HypixelNickSkinsCatalog() {
    }

    public static final class Entry {
        public final String name;
        public final String model;
        public final String hash;

        private Entry(String name, String model, String hash) {
            this.name = name;
            this.model = model;
            this.hash = hash;
        }

        public boolean isSlim() {
            return "slim".equalsIgnoreCase(this.model);
        }

        public String getTextureUrl() {
            return TEXTURE_URL_PREFIX + this.hash;
        }

        public String getTexturesBase64() {
            String url = getTextureUrl();
            String json;
            if (isSlim()) {
                json = "{\"textures\":{\"SKIN\":{\"url\":\"" + url + "\",\"metadata\":{\"model\":\"slim\"}}}}";
            } else {
                json = "{\"textures\":{\"SKIN\":{\"url\":\"" + url + "\"}}}";
            }
            return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    public static List<Entry> getEntries() {
        ensureLoaded();
        return entriesCache;
    }

    public static Entry getFirstOrNull() {
        List<Entry> list = getEntries();
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * Resolves an entry by exact skin display name (case-insensitive) or texture hash / URL.
     */
    public static Entry findByRef(String ref) {
        if (ref == null) {
            return null;
        }
        String trimmed = ref.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        ensureLoaded();
        Entry byName = byNameLowerCache.get(trimmed.toLowerCase(Locale.ROOT));
        if (byName != null) {
            return byName;
        }
        String normalizedHash = extractHash(trimmed);
        if (normalizedHash.isEmpty()) {
            return null;
        }
        return byHashLowerCache.get(normalizedHash.toLowerCase(Locale.ROOT));
    }

    public static String extractHash(String hashOrUrl) {
        if (hashOrUrl == null) {
            return "";
        }
        String s = hashOrUrl.trim();
        if (s.startsWith("https://textures.minecraft.net/texture/")) {
            s = s.substring("https://textures.minecraft.net/texture/".length());
        } else if (s.startsWith(TEXTURE_URL_PREFIX)) {
            s = s.substring(TEXTURE_URL_PREFIX.length());
        }
        int query = s.indexOf('?');
        if (query >= 0) {
            s = s.substring(0, query);
        }
        int slash = s.lastIndexOf('/');
        if (slash >= 0 && slash + 1 < s.length()) {
            s = s.substring(slash + 1);
        }
        return s.trim();
    }

    private static void ensureLoaded() {
        if (entriesCache != null) {
            return;
        }
        synchronized (HypixelNickSkinsCatalog.class) {
            if (entriesCache != null) {
                return;
            }
            List<Entry> loaded = new ArrayList<Entry>();
            Map<String, Entry> byName = new HashMap<String, Entry>();
            Map<String, Entry> byHash = new HashMap<String, Entry>();
            InputStream stream = HypixelNickSkinsCatalog.class.getResourceAsStream(RESOURCE_PATH);
            if (stream != null) {
                try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    JsonElement root = new JsonParser().parse(reader);
                    if (root != null && root.isJsonArray()) {
                        JsonArray arr = root.getAsJsonArray();
                        for (int i = 0; i < arr.size(); i++) {
                            JsonElement el = arr.get(i);
                            if (el == null || !el.isJsonObject()) {
                                continue;
                            }
                            JsonObject obj = el.getAsJsonObject();
                            String name = getString(obj, "name");
                            String model = "slim".equalsIgnoreCase(getString(obj, "model")) ? "slim" : "default";
                            String hash = getString(obj, "hash");
                            if (name.isEmpty() || hash.isEmpty()) {
                                continue;
                            }
                            Entry entry = new Entry(name, model, hash);
                            loaded.add(entry);
                            byName.put(name.toLowerCase(Locale.ROOT), entry);
                            String hashKey = hash.toLowerCase(Locale.ROOT);
                            if (!byHash.containsKey(hashKey)) {
                                byHash.put(hashKey, entry);
                            }
                        }
                    }
                } catch (Throwable t) {
                    System.err.println("[gomod] Failed to load hypixel_nick_skins.json: " + t.getMessage());
                }
            }
            entriesCache = Collections.unmodifiableList(loaded);
            byNameLowerCache = Collections.unmodifiableMap(byName);
            byHashLowerCache = Collections.unmodifiableMap(byHash);
        }
    }

    private static String getString(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) {
            return "";
        }
        return obj.get(key).getAsString().trim();
    }
}
