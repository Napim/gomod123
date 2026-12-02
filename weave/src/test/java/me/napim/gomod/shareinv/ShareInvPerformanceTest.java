package me.napim.gomod.shareinv;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.napim.gomod.features.InventoryHUD;
import org.junit.Test;

import java.util.Arrays;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Pure unit tests for ShareInv snapshot serialization, diffing, and Friend HUD distance formatting. */
public final class ShareInvPerformanceTest {

    @Test
    public void serializeSnapshotMatchesExpectedJsonStructure() {
        int[] ids = new int[40];
        int[] counts = new int[40];
        int[] metas = new int[40];
        Arrays.fill(ids, -1);
        ids[0] = 276;
        counts[0] = 1;
        metas[0] = 12;
        ids[39] = 310;
        counts[39] = 1;
        metas[39] = 0;

        String raw = ShareInvManager.serializeInventorySnapshotJson(
                "sess-1\"a\\b", 4, 18.5f, 20.0f, 19, 4.5f, 14, 7, 0.25f, true,
                ids, counts, metas, new StringBuilder());
        JsonObject root = new JsonParser().parse(raw).getAsJsonObject();

        assertEquals("inv", root.get("type").getAsString());
        assertEquals("sess-1\"a\\b", root.get("sessionId").getAsString());
        assertEquals(4, root.get("selectedSlot").getAsInt());
        assertEquals(18.5f, root.get("health").getAsFloat(), 0.001f);
        assertEquals(18.5f, root.get("hp").getAsFloat(), 0.001f);
        assertEquals(20.0f, root.get("healthMax").getAsFloat(), 0.001f);
        assertEquals(20.0f, root.get("maxHealth").getAsFloat(), 0.001f);
        assertEquals(19, root.get("food").getAsInt());
        assertEquals(4.5f, root.get("foodSat").getAsFloat(), 0.001f);
        assertEquals(14, root.get("armorPoints").getAsInt());
        assertEquals(7, root.get("xpLevel").getAsInt());
        assertEquals(7, root.get("level").getAsInt());
        assertEquals(0.25f, root.get("xpBar").getAsFloat(), 0.001f);
        assertEquals(0.25f, root.get("experience").getAsFloat(), 0.001f);
        assertTrue(root.get("inGame").getAsBoolean());

        JsonObject hud = root.getAsJsonObject("hud");
        assertNotNull(hud);
        assertEquals(4, hud.get("selectedSlot").getAsInt());
        assertEquals(18.5f, hud.get("health").getAsFloat(), 0.001f);
        assertEquals(7, hud.get("xpLevel").getAsInt());

        JsonObject items = root.getAsJsonObject("items");
        assertNotNull(items);
        assertEquals(4, items.get("__gomod_sel").getAsInt());
        JsonArray slot0 = items.getAsJsonArray("0");
        assertEquals(276, slot0.get(0).getAsInt());
        assertEquals(1, slot0.get(1).getAsInt());
        assertEquals(12, slot0.get(2).getAsInt());
        JsonArray slot39 = items.getAsJsonArray("39");
        assertEquals(310, slot39.get(0).getAsInt());
        assertFalse(items.has("1"));

        String nonFinite = ShareInvManager.serializeInventorySnapshotJson(
                "s2", 0, Float.NaN, Float.POSITIVE_INFINITY, 20, Float.NEGATIVE_INFINITY, 0, 0, Float.NaN, false,
                ids, counts, metas, null);
        JsonObject nfRoot = new JsonParser().parse(nonFinite).getAsJsonObject();
        assertEquals(0.0f, nfRoot.get("health").getAsFloat(), 0.0001f);
        assertEquals(0.0f, nfRoot.get("healthMax").getAsFloat(), 0.0001f);
        assertEquals(0.0f, nfRoot.get("foodSat").getAsFloat(), 0.0001f);
        assertEquals(0.0f, nfRoot.get("xpBar").getAsFloat(), 0.0001f);
        assertFalse(nfRoot.get("inGame").getAsBoolean());
    }

    @Test
    public void outboundTrackerSkipsUnchangedUpToResyncAndDetectsChanges() {
        ShareInvManager.OutboundSnapshotTracker tracker = new ShareInvManager.OutboundSnapshotTracker();
        int[] ids = new int[40];
        int[] counts = new int[40];
        int[] metas = new int[40];
        Arrays.fill(ids, -1);
        ids[0] = 268;
        counts[0] = 1;

        assertTrue(tracker.shouldSendAndRecord("s1", 0, 20f, 20f, 20, 5f, 8, 1, 0.5f, true, ids, counts, metas));
        for (int i = 0; i < ShareInvManager.UNCHANGED_RESYNC_CYCLES; i++) {
            assertFalse("Skip #" + i,
                    tracker.shouldSendAndRecord("s1", 0, 20f, 20f, 20, 5f, 8, 1, 0.5f, true, ids, counts, metas));
        }
        assertTrue("Periodic resync should trigger",
                tracker.shouldSendAndRecord("s1", 0, 20f, 20f, 20, 5f, 8, 1, 0.5f, true, ids, counts, metas));

        assertFalse(tracker.shouldSendAndRecord("s1", 0, 20f, 20f, 20, 5f, 8, 1, 0.5f, true, ids, counts, metas));
        // Slot change
        metas[0] = 1;
        assertTrue(tracker.shouldSendAndRecord("s1", 0, 20f, 20f, 20, 5f, 8, 1, 0.5f, true, ids, counts, metas));
        // Hotbar change
        assertTrue(tracker.shouldSendAndRecord("s1", 2, 20f, 20f, 20, 5f, 8, 1, 0.5f, true, ids, counts, metas));
        // Health change
        assertTrue(tracker.shouldSendAndRecord("s1", 2, 19.5f, 20f, 20, 5f, 8, 1, 0.5f, true, ids, counts, metas));
        // Session change
        assertTrue(tracker.shouldSendAndRecord("s2", 2, 19.5f, 20f, 20, 5f, 8, 1, 0.5f, true, ids, counts, metas));
        // Reset forces next send
        assertFalse(tracker.shouldSendAndRecord("s2", 2, 19.5f, 20f, 20, 5f, 8, 1, 0.5f, true, ids, counts, metas));
        tracker.reset();
        assertTrue(tracker.shouldSendAndRecord("s2", 2, 19.5f, 20f, 20, 5f, 8, 1, 0.5f, true, ids, counts, metas));
    }

    @Test
    public void parseInvPeerAndDiffDetectsOnlyRealChanges() {
        String raw = "{\"type\":\"inv_peer\",\"sessionId\":\"abc\",\"from\":\"Teammate\",\"inGame\":false,"
                + "\"hud\":{\"selectedSlot\":6,\"hp\":15.0,\"maxHealth\":20.0,\"level\":4,\"experience\":0.75},"
                + "\"items\":{\"2\":[261,1,0],\"__gomod_sel\":5}}";
        JsonObject msg = new JsonParser().parse(raw).getAsJsonObject();
        ShareInvManager.ParsedInvPeer parsed = ShareInvManager.parseInvPeerMessage(msg, true);

        assertEquals("abc", parsed.sessionId);
        assertEquals("Teammate", parsed.from);
        assertEquals(1, parsed.uiState);
        assertEquals(6, parsed.selectedSlot);
        assertEquals(5, parsed.embeddedSelectedSlot);
        assertEquals(15.0f, parsed.health, 0.001f);
        assertEquals(20.0f, parsed.healthMax, 0.001f);
        assertEquals(4, parsed.xpLevel);
        assertEquals(0.75f, parsed.xpBar, 0.001f);
        assertTrue(parsed.hasItems);
        assertEquals(261, parsed.itemIds[2]);
        assertEquals(1, parsed.itemCounts[2]);
        assertEquals(0, parsed.itemDamages[2]);
        assertEquals(-1, parsed.itemIds[0]);
        assertNotNull(parsed.debugSummary);

        int[] prevIds = new int[40];
        int[] prevCounts = new int[40];
        int[] prevDamages = new int[40];
        Arrays.fill(prevIds, -1);
        prevIds[2] = 261;
        prevCounts[2] = 1;
        prevDamages[2] = 0;

        assertFalse(ShareInvManager.diffRemoteSlotArrays(
                prevIds, prevCounts, prevDamages,
                parsed.itemIds, parsed.itemCounts, parsed.itemDamages));

        prevDamages[2] = 3;
        assertTrue(ShareInvManager.diffRemoteSlotArrays(
                prevIds, prevCounts, prevDamages,
                parsed.itemIds, parsed.itemCounts, parsed.itemDamages));

        prevDamages[2] = 0;
        prevIds[9] = 262;
        prevCounts[9] = 16;
        assertTrue(ShareInvManager.diffRemoteSlotArrays(
                prevIds, prevCounts, prevDamages,
                parsed.itemIds, parsed.itemCounts, parsed.itemDamages));
    }

    @Test
    public void formatTeammateDirectionDistTextMatchesExpectedFormatting() {
        double[] samples = {0.0, 1.24, 1.26, 42.7, 99.96};
        for (double d : samples) {
            assertEquals(String.format(Locale.ROOT, "%.1fm", d),
                    InventoryHUD.formatTeammateDirectionDistText(d, 0.0, false));
        }
        assertEquals("10.0m (\u00A7f\u25CF\u00A7r 0.4)",
                InventoryHUD.formatTeammateDirectionDistText(10.0, 0.4, true));
        assertEquals("10.0m (\u00A7f\u25B2\u00A7r 0.5)",
                InventoryHUD.formatTeammateDirectionDistText(10.0, 0.5, true));
        assertEquals("10.0m (\u00A7a\u25B2\u00A7r 2.0)",
                InventoryHUD.formatTeammateDirectionDistText(10.0, 2.0, true));
        assertEquals("10.0m (\u00A7f\u25BC\u00A7r 0.5)",
                InventoryHUD.formatTeammateDirectionDistText(10.0, -0.5, true));
        assertEquals("10.0m (\u00A7c\u25BC\u00A7r 2.0)",
                InventoryHUD.formatTeammateDirectionDistText(10.0, -2.0, true));
    }
}
