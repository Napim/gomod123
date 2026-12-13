package me.napim.gomod.features;

import org.junit.Test;
import static org.junit.Assert.*;

public class ChestGiftsTest {
    @Test public void giftSelectionsMatchBothAnnouncementFormsAndFormattedItems() {
        int mask = 0;
        for (ChestGifts.Rarity rarity : ChestGifts.Rarity.values()) {
            String gift = rarity.name() + " Gift";
            String article = rarity == ChestGifts.Rarity.EPIC ? "an " : "a ";
            assertEquals(rarity, ChestGifts.announcementRarity("You found " + article + gift + "!"));
            assertEquals(rarity, ChestGifts.announcementRarity("864KD found " + article + gift + " in a chest!"));
            assertEquals(rarity, ChestGifts.itemRarity("\u00a7a\u00a7l" + gift));
            assertEquals(0, mask & rarity.bit);
            mask |= rarity.bit;
        }
        assertEquals(15, mask);
    }

    @Test public void matchesGiftFindsFromChatLogs() {
        assertTrue(ChestGifts.isAnnouncement("violettflowers found an EPIC Gift in a chest!"));
        assertTrue(ChestGifts.isAnnouncement("864KD found a \u00a76LEGENDARY Gift\u00a7r in a chest!"));
        assertTrue(ChestGifts.isAnnouncement("You found a COMMON Gift!"));
        assertTrue(ChestGifts.isAnnouncement("You found a RARE Gift!"));
        assertFalse(ChestGifts.isAnnouncement("Alex: You found a COMMON Gift!"));
        assertFalse(ChestGifts.isAnnouncement("Alex sent you a LEGENDARY Gift!"));
        assertFalse(ChestGifts.isAnnouncement("Alex found a COMMON Gift!"));
    }

    @Test public void matchesOnlyWholeRarityItemNames() {
        assertTrue(ChestGifts.isGiftName("\u00a7a\u00a7lCOMMON Gift"));
        assertTrue(ChestGifts.isGiftName("\u00a7b\u00a7lRARE Gift"));
        assertTrue(ChestGifts.isGiftName("\u00a75\u00a7lEPIC Gift"));
        assertTrue(ChestGifts.isGiftName("\u00a76\u00a7lLEGENDARY Gift"));
        assertFalse(ChestGifts.isGiftName("Gift"));
        assertFalse(ChestGifts.isGiftName("Rare Gift Box"));
        assertFalse(ChestGifts.isGiftName("Gift Shop"));
    }
}
