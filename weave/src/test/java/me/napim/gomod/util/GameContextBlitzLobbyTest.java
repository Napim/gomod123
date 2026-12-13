package me.napim.gomod.util;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GameContextBlitzLobbyTest {
    private static final String BLITZ_TITLE = "blitz sg";
    private static final List<String> BLITZ_HOUR_LOBBY = Arrays.asList(
            "starting in \uD83C\uDF814:55", "blitz hour\uD83D\uDC79",
            "coins: 1", "teams wins: 1", "solo wins: 1", "kills: 1");

    @Test
    public void blitzHourLobbyDoesNotTriggerPregameItems() {
        assertFalse(GameContext.isBlitzPregameLobbyFromSidebar(BLITZ_TITLE, BLITZ_HOUR_LOBBY));
        assertFalse(GameContext.isHypixelPregameLobbyFromSidebar(BLITZ_TITLE, BLITZ_HOUR_LOBBY));
        assertTrue(GameContext.isHypixelLobbyFromSidebar(BLITZ_TITLE, BLITZ_HOUR_LOBBY));
    }

    @Test
    public void mapWaitingRoomStillTriggersPregameItems() {
        List<String> pregame = Arrays.asList("mode: solo", "starting in 00\uD83C\uDF6D:51 to",
                "players: 6/12\uD83D\uDC7E", "map: woodlands\uD83D\uDC0D");
        assertTrue(GameContext.isBlitzPregameLobbyFromSidebar(BLITZ_TITLE, pregame));
        assertTrue(GameContext.isHypixelPregameLobbyFromSidebar(BLITZ_TITLE, pregame));
        assertFalse(GameContext.isHypixelLobbyFromSidebar(BLITZ_TITLE, pregame));
    }
}
