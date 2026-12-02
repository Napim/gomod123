package me.napim.gomod.features;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Merge an individual client's edits into the latest document under the config file lock. */
final class ConfigFileMerge {
    private ConfigFileMerge() {}

    static JsonObject apply(JsonObject before, JsonObject local, JsonObject disk,
                            boolean normalizing) {
        JsonObject result = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : disk.entrySet()) result.add(entry.getKey(), entry.getValue());
        Set<String> keys = new HashSet<>();
        for (Map.Entry<String, JsonElement> entry : local.entrySet()) keys.add(entry.getKey());
        if (!normalizing) {
            for (Map.Entry<String, JsonElement> entry : before.entrySet()) keys.add(entry.getKey());
        }
        for (String key : keys) {
            JsonElement old = before.get(key);
            JsonElement value = local.get(key);
            JsonElement remote = disk.get(key);
            if (Objects.equals(old, value)) continue;
            if (value != null && value.isJsonObject() && remote != null && remote.isJsonObject()
                    && (old == null || old.isJsonObject())) {
                result.add(key, apply(old == null ? new JsonObject() : old.getAsJsonObject(),
                        value.getAsJsonObject(), remote.getAsJsonObject(), normalizing));
            } else if (!normalizing || Objects.equals(old, remote)) {
                if (value == null) result.remove(key);
                else result.add(key, value);
            }
        }
        return result;
    }
}
