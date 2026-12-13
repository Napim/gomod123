package me.napim.gomod.features;

import org.junit.Test;

import java.util.UUID;

import static org.junit.Assert.*;

/** Regression tests for light-red pregame nametags on nicked players when Better Player Format > TAGS is enabled. */
public final class BlitzChatNameDisplayPregameNickTest {
    private static final UUID NICK_UUID = UUID.fromString("12345678-1234-1111-8000-123456789abc");
    private static final UUID ORDINARY_UUID = UUID.randomUUID();
    private static final String LIGHT_RED_NICK = "\u00a7cNickOne\u00a7r";

    @Test
    public void unresolvedNickInPregameLobbyUsesLightRedNametag() {
        assertEquals(
                LIGHT_RED_NICK,
                BlitzChatNameDisplay.resolveNametagLine(null, NICK_UUID, "NickOne", true, true, false, false, false));

        assertEquals(
                LIGHT_RED_NICK,
                BlitzChatNameDisplay.resolveNametagLine(
                        "[12,345] [MVP+] NickOne", NICK_UUID, "NickOne", true, true, false, false, false));
    }

    @Test
    public void denickedNickInPregameLobbyUsesFormattedStatsWhenLoadedAndFallsBackToLightRed() {
        String formatted = "[12,345] [MVP+] NickOne";
        assertEquals(
                formatted,
                BlitzChatNameDisplay.resolveNametagLine(formatted, NICK_UUID, "NickOne", true, true, false, false, true));

        assertEquals(
                LIGHT_RED_NICK,
                BlitzChatNameDisplay.resolveNametagLine(null, NICK_UUID, "NickOne", true, true, false, false, true));
        assertEquals(
                LIGHT_RED_NICK,
                BlitzChatNameDisplay.resolveNametagLine("", NICK_UUID, "NickOne", true, true, false, false, true));
    }

    @Test
    public void ordinaryPlayersAndExcludedContextsKeepFormattedLineUnchanged() {
        String formatted = "[1,000] [VIP] NormalPlayer";
        assertEquals(
                formatted,
                BlitzChatNameDisplay.resolveNametagLine(formatted, ORDINARY_UUID, "NormalPlayer", true, true, false, false, false));
        assertNull(
                BlitzChatNameDisplay.resolveNametagLine(null, ORDINARY_UUID, "NormalPlayer", true, true, false, false, false));

        assertEquals(
                formatted,
                BlitzChatNameDisplay.resolveNametagLine(formatted, NICK_UUID, "NickOne", false, true, false, false, false));
        assertNull(
                BlitzChatNameDisplay.resolveNametagLine(null, NICK_UUID, "NickOne", false, true, false, false, false));

        assertEquals(
                formatted,
                BlitzChatNameDisplay.resolveNametagLine(formatted, NICK_UUID, "NickOne", true, false, false, false, false));
        assertNull(
                BlitzChatNameDisplay.resolveNametagLine(null, NICK_UUID, "NickOne", true, false, false, false, false));

        assertEquals(
                formatted,
                BlitzChatNameDisplay.resolveNametagLine(formatted, NICK_UUID, "NickOne", true, true, true, false, false));
        assertEquals(
                formatted,
                BlitzChatNameDisplay.resolveNametagLine(formatted, NICK_UUID, "NickOne", true, true, false, true, false));
    }

    @Test
    public void replaceNameSegmentAppliesLightRedAndStripsFakeRanksWhileKeepingSuffixes() {
        assertEquals(
                LIGHT_RED_NICK,
                BlitzChatNameDisplay.replaceNameSegment("\u00a7fNickOne", "NickOne", "NickOne", LIGHT_RED_NICK));

        assertEquals(
                LIGHT_RED_NICK,
                BlitzChatNameDisplay.replaceNameSegment("\u00a7a[VIP] NickOne", "NickOne", "NickOne", LIGHT_RED_NICK));

        assertEquals(
                LIGHT_RED_NICK,
                BlitzChatNameDisplay.replaceNameSegment(
                        "\u00a7b[MVP\u00a7c+\u00a7b] NickOne", "NickOne", "NickOne", LIGHT_RED_NICK));

        assertEquals(
                LIGHT_RED_NICK + " \u00a7a42ms",
                BlitzChatNameDisplay.replaceNameSegment(
                        "\u00a76[MVP\u00a7c++\u00a76] NickOne \u00a7a42ms", "NickOne", "NickOne", LIGHT_RED_NICK));

        String secondaryRow = "20 \u2764";
        assertSame(
                secondaryRow,
                BlitzChatNameDisplay.replaceNameSegment(secondaryRow, "NickOne", "NickOne", LIGHT_RED_NICK));
    }
}
