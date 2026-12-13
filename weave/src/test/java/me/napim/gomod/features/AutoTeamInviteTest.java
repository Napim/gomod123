package me.napim.gomod.features;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import static me.napim.gomod.features.AutoTeamInvite.inviterFromPrompt;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class AutoTeamInviteTest {
    @Test
    public void readsTheAcceptTargetFromTheLoggedInvitePrompt() {
        assertEquals("CyclopsTonight", inviterFromPrompt(
                "\u00a7a[CLICK HERE]\u00a7r to accept or use /team accept \u00a7eCyclopsTonight"));
        assertEquals("72Thomas", inviterFromPrompt("[CLICK HERE] to accept or use /team accept 72Thomas"));
        assertNull(inviterFromPrompt("Amazing_and_Maxi has requested to team with you!"));
    }

    @Test
    public void ignoresPlayerChatPartyInvitesAndUnexpectedCommandArguments() {
        String prompt = "[CLICK HERE] to accept or use /team accept Selected_Player";

        assertNull(inviterFromPrompt("[MVP+] Someone: " + prompt));
        assertNull(inviterFromPrompt("[CLICK HERE] to accept or use /party accept Selected_Player"));
        assertNull(inviterFromPrompt("Team request sent to Selected_Player!"));
        assertNull(inviterFromPrompt(prompt + " /team leave"));
        assertNull(inviterFromPrompt(prompt + "!"));
        assertNull(inviterFromPrompt(prompt + "XX"));
        assertNull(inviterFromPrompt(null));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void savedSelectionsAreExactAndRequireOptIn() throws Exception {
        Class.forName("net.minecraft.init.Bootstrap").getMethod("register").invoke(null);
        Field enabled = ConfigManager.class.getDeclaredField("autoTeamInviteEnabled");
        Field acceptEveryone = ConfigManager.class.getDeclaredField("autoTeamInviteAcceptEveryone");
        Field playersField = ConfigManager.class.getDeclaredField("autoTeamInvitePlayers");
        Method read = ConfigManager.class.getDeclaredMethod("readAutoTeamInviteSettings", JsonObject.class);
        enabled.setAccessible(true);
        acceptEveryone.setAccessible(true);
        playersField.setAccessible(true);
        read.setAccessible(true);

        boolean previousEnabled = enabled.getBoolean(null);
        boolean previousAcceptEveryone = acceptEveryone.getBoolean(null);
        Map<String, String> players = (Map<String, String>) playersField.get(null);
        Map<String, String> previousPlayers = new LinkedHashMap<>(players);
        try {
            players.clear();
            JsonObject config = new JsonParser().parse("{\"autoTeamInvitePlayers\":{"
                    + "\"selected_player\":\"Selected_Player\",\"72thomas\":\"72Thomas\","
                    + "\"intruder\":\"WrongName\",\"invalid name\":\"invalid name\"}}").getAsJsonObject();
            read.invoke(null, config);
            assertFalse(ConfigManager.shouldAutoAcceptTeamInvite("Selected_Player"));

            config.addProperty("autoTeamInviteEnabled", true);
            read.invoke(null, config);
            assertTrue(ConfigManager.shouldAutoAcceptTeamInvite("SELECTED_player"));
            assertTrue(ConfigManager.shouldAutoAcceptTeamInvite("72Thomas"));
            assertFalse(ConfigManager.shouldAutoAcceptTeamInvite("Selected_Player2"));
            assertFalse(ConfigManager.shouldAutoAcceptTeamInvite("Amazing_and_Maxi"));
            assertFalse(ConfigManager.shouldAutoAcceptTeamInvite("Intruder"));
            assertFalse(ConfigManager.shouldAutoAcceptTeamInvite("invalid name"));

            config.addProperty("autoTeamInviteAcceptEveryone", true);
            read.invoke(null, config);
            assertTrue(ConfigManager.shouldAutoAcceptTeamInvite("Selected_Player"));
            assertTrue(ConfigManager.shouldAutoAcceptTeamInvite("Amazing_and_Maxi"));
            assertFalse(ConfigManager.shouldAutoAcceptTeamInvite("invalid name"));
            assertFalse(ConfigManager.shouldAutoAcceptTeamInvite(null));

            config.addProperty("autoTeamInviteEnabled", false);
            read.invoke(null, config);
            assertFalse(ConfigManager.shouldAutoAcceptTeamInvite("Amazing_and_Maxi"));

            config.addProperty("autoTeamInviteEnabled", true);
            config.addProperty("autoTeamInviteAcceptEveryone", false);
            read.invoke(null, config);
            assertTrue(ConfigManager.shouldAutoAcceptTeamInvite("Selected_Player"));
            assertFalse(ConfigManager.shouldAutoAcceptTeamInvite("Amazing_and_Maxi"));
        } finally {
            players.clear();
            players.putAll(previousPlayers);
            enabled.setBoolean(null, previousEnabled);
            acceptEveryone.setBoolean(null, previousAcceptEveryone);
        }
    }
}
