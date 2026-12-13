package me.napim.gomod.features;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HypixelNickSkinsCatalogTest {

    @Test
    public void catalogContainsAll230UniqueHypixelNickSkins() {
        List<HypixelNickSkinsCatalog.Entry> entries = HypixelNickSkinsCatalog.getEntries();
        assertEquals(230, entries.size());

        Set<String> names = new HashSet<String>();
        for (HypixelNickSkinsCatalog.Entry entry : entries) {
            assertNotNull(entry.name);
            assertFalse(entry.name.trim().isEmpty());
            assertFalse("My Skin should be excluded", "My Skin".equalsIgnoreCase(entry.name));
            assertTrue("Duplicate skin name: " + entry.name, names.add(entry.name));

            assertTrue("Invalid model for " + entry.name + ": " + entry.model,
                    "default".equals(entry.model) || "slim".equals(entry.model));
            assertTrue("Invalid hash for " + entry.name + ": " + entry.hash,
                    entry.hash != null && entry.hash.matches("[0-9a-fA-F]{16,128}"));
            assertEquals("http://textures.minecraft.net/texture/" + entry.hash, entry.getTextureUrl());

            String decoded = new String(Base64.getDecoder().decode(entry.getTexturesBase64()), StandardCharsets.UTF_8);
            JsonObject root = new JsonParser().parse(decoded).getAsJsonObject();
            JsonObject skin = root.getAsJsonObject("textures").getAsJsonObject("SKIN");
            assertEquals(entry.getTextureUrl(), skin.get("url").getAsString());
            if (entry.isSlim()) {
                assertEquals("slim", skin.getAsJsonObject("metadata").get("model").getAsString());
            } else {
                assertFalse(skin.has("metadata"));
            }
        }
    }

    @Test
    public void findByRefResolvesByNameAndHashCaseInsensitively() {
        HypixelNickSkinsCatalog.Entry alex = HypixelNickSkinsCatalog.findByRef("  aLeX  ");
        assertNotNull(alex);
        assertEquals("Alex", alex.name);
        assertTrue(alex.isSlim());

        HypixelNickSkinsCatalog.Entry byHash = HypixelNickSkinsCatalog.findByRef(alex.hash.toUpperCase());
        assertNotNull(byHash);
        assertEquals("Alex", byHash.name);

        HypixelNickSkinsCatalog.Entry byUrl = HypixelNickSkinsCatalog.findByRef("https://textures.minecraft.net/texture/" + alex.hash);
        assertNotNull(byUrl);
        assertEquals("Alex", byUrl.name);

        assertNull(HypixelNickSkinsCatalog.findByRef(null));
        assertNull(HypixelNickSkinsCatalog.findByRef("   "));
        assertNull(HypixelNickSkinsCatalog.findByRef("NonExistentHypixelSkin12345"));
    }
}
