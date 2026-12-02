package me.napim.gomod.features;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class BlitzFlameKillEffectTrackerTest {

    @Test
    public void recognizesKillEffectAlreadyInlineOnKitRow() {
        assertTrue(BlitzFlameKillEffectTracker.hasExistingKillEffectForKit(
                Collections.singletonList("Kit: Guardian  §fKE: §dRegeneration")));
    }

    @Test
    public void recognizesKillEffectOnRowImmediatelyAfterKit() {
        assertTrue(BlitzFlameKillEffectTracker.hasExistingKillEffectForKit(
                Arrays.asList("§fKE: §dRegeneration", "Kit: Guardian")));
    }

    @Test
    public void doesNotTreatKillEffectBeforeKitAsDuplicate() {
        assertFalse(BlitzFlameKillEffectTracker.hasExistingKillEffectForKit(
                Arrays.asList("Kit: Guardian", "§fKE: §dRegeneration")));
    }
}
