package me.napim.gomod.features;

import org.junit.Test;
import static org.junit.Assert.*;

public class SpectatorPrivacyTest {
    private final SpectatorPrivacy privacy = new SpectatorPrivacy();
    private final Object world = new Object();

    @Test public void remembersRawNickAfterDeathUntilWorldChanges() {
        assertFalse(privacy.observe(world, "RealName", "RealName", "\u00a76[MVP++] Alias", false, true));
        assertTrue(privacy.observe(world, "RealName", "RealName", null, true, true));
        assertFalse(privacy.observe(world, "RealName", "Alias", null, true, false));
        assertFalse(privacy.observe(new Object(), "RealName", "realname", "[VIP] RealName", true, true));
    }

    @Test public void protectsMissingIdentityAndProfileNickOnlyWhenSpectating() {
        assertFalse(privacy.observe(world, "Alex", null, null, false, true));
        assertTrue(privacy.observe(world, "Alex", null, null, true, true));
        assertFalse(privacy.observe(world, "Alex", "Alex", null, true, true));
        assertTrue(privacy.observe(world, "Alex", "Alias", null, true, true));
        assertFalse(privacy.observe(world, "Alex", "Alias", null, false, true));
    }

    @Test public void neverUsesReservedOrOccupiedSlots() {
        for (int key = 1; key <= 9; key++) {
            assertFalse(SpectatorHotbar.available(key - 1, true));
            assertEquals(key != 1 && key != 5 && key != 8 && key != 9,
                    SpectatorHotbar.available(key - 1, false));
        }
    }
}
