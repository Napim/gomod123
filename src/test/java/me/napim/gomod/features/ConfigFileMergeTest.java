package me.napim.gomod.features;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ConfigFileMergeTest {
    private static JsonObject json(String text) {
        return new JsonParser().parse(text).getAsJsonObject();
    }

    @Test
    public void staleClientKeepsOtherClientsEditsAcrossTwoSaves() {
        JsonObject before = json("{hud:{x:1,y:2},step:1}");
        JsonObject local = json("{hud:{x:3,y:2},step:1}");
        JsonObject disk = json("{hud:{x:1,y:4},step:2,other:true}");
        JsonObject merged = ConfigFileMerge.apply(before, local, disk, false);
        assertEquals(json("{hud:{x:3,y:4},step:2,other:true}"), merged);
        assertEquals(merged, ConfigFileMerge.apply(local, local, merged, false));
        assertEquals(json("{hud:{y:4},step:2,other:true}"),
                ConfigFileMerge.apply(local, json("{hud:{y:2},step:1}"), merged, false));
    }

    @Test
    public void normalizingAnOldProfileKeepsNewerChoicesAndUnknownFields() {
        assertEquals(json("{hud:{x:5,y:2},other:true}"), ConfigFileMerge.apply(
                json("{}"), json("{hud:{x:1,y:2}}"), json("{hud:{x:5},other:true}"), true));
    }
}
