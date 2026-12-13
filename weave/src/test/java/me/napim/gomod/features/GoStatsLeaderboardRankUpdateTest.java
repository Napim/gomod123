package me.napim.gomod.features;

import com.google.gson.JsonObject;
import org.junit.Test;

import java.lang.reflect.Constructor;

import static org.junit.Assert.assertEquals;

public final class GoStatsLeaderboardRankUpdateTest {

    @Test
    public void updatesRankAndColorsOnUpgradeFromFreshProfile() throws Exception {
        GoStatsLeaderboardClient.Player previous = player("VIP", "[VIP]", 0xFF55FF55, "", "");
        JsonObject profile = baseProfile("0123456789abcdef0123456789abcdef", "TestPlayer");
        profile.addProperty("monthlyPackageRank", "SUPERSTAR");
        profile.addProperty("newPackageRank", "MVP_PLUS");
        profile.addProperty("rankPlusColor", "DARK_RED");
        profile.addProperty("monthlyRankColor", "AQUA");

        GoStatsLeaderboardClient.Player updated = GoStatsLeaderboardClient.withRankInfoFallback(
                GoStatsLeaderboardClient.fromFreshHypixelProfile(previous, profile, "overall", "kills", ""),
                previous);

        assertEquals("MVP++", updated.rankDisplay);
        assertEquals("[MVP++]", updated.rankTag);
        assertEquals("DARK_RED", updated.rankPlusColor);
        assertEquals("AQUA", updated.monthlyRankColor);
        assertEquals(0xFF55FFFF, updated.rankColor);
    }

    @Test
    public void clearsMonthlyRankColorWhenMvpPlusPlusExpiresToMvpPlus() throws Exception {
        GoStatsLeaderboardClient.Player previous = player("MVP++", "[MVP++]", 0xFF55FFFF, "DARK_RED", "AQUA");
        JsonObject profile = baseProfile("0123456789abcdef0123456789abcdef", "TestPlayer");
        profile.addProperty("monthlyPackageRank", "NONE");
        profile.addProperty("newPackageRank", "MVP_PLUS");
        profile.addProperty("rankPlusColor", "GOLD");
        profile.addProperty("monthlyRankColor", "AQUA");

        GoStatsLeaderboardClient.Player updated = GoStatsLeaderboardClient.withRankInfoFallback(
                GoStatsLeaderboardClient.fromFreshHypixelProfile(previous, profile, "overall", "kills", ""),
                previous);

        assertEquals("MVP+", updated.rankDisplay);
        assertEquals("[MVP+]", updated.rankTag);
        assertEquals("GOLD", updated.rankPlusColor);
        assertEquals("", updated.monthlyRankColor);
        assertEquals(0xFF55FFFF, updated.rankColor);
    }

    @Test
    public void downgradesToDefaultWithoutRestoringPreviousRankTag() throws Exception {
        GoStatsLeaderboardClient.Player previous = player("VIP+", "[VIP+]", 0xFF55FF55, "", "");
        JsonObject profile = baseProfile("0123456789abcdef0123456789abcdef", "TestPlayer");

        GoStatsLeaderboardClient.Player updated = GoStatsLeaderboardClient.withRankInfoFallback(
                GoStatsLeaderboardClient.fromFreshHypixelProfile(previous, profile, "overall", "kills", ""),
                previous);

        assertEquals("Default", updated.rankDisplay);
        assertEquals("", updated.rankTag);
        assertEquals("", updated.rankPlusColor);
        assertEquals("", updated.monthlyRankColor);
        assertEquals(0xFFAAAAAA, updated.rankColor);
    }

    @Test
    public void preservesPreviousRankWhenProfileIsBlitzOnly() throws Exception {
        GoStatsLeaderboardClient.Player previous = player("MVP++", "[MVP++]", 0xFFFFAA00, "RED", "GOLD");
        JsonObject profile = baseProfile("0123456789abcdef0123456789abcdef", "TestPlayer");
        HypixelPlayerRequests.tag(profile, false, "gostats123", System.currentTimeMillis(), true);

        GoStatsLeaderboardClient.Player updated = GoStatsLeaderboardClient.withRankInfoFallback(
                GoStatsLeaderboardClient.fromFreshHypixelProfile(previous, profile, "overall", "kills", ""),
                previous);

        assertEquals("MVP++", updated.rankDisplay);
        assertEquals("[MVP++]", updated.rankTag);
        assertEquals("RED", updated.rankPlusColor);
        assertEquals("GOLD", updated.monthlyRankColor);
        assertEquals(0xFFFFAA00, updated.rankColor);
    }

    private static JsonObject baseProfile(String uuid, String displayName) {
        JsonObject profile = new JsonObject();
        profile.addProperty("uuid", uuid);
        profile.addProperty("displayname", displayName);
        JsonObject hungerGames = new JsonObject();
        hungerGames.addProperty("kills", 100);
        hungerGames.addProperty("wins", 10);
        hungerGames.addProperty("deaths", 20);
        hungerGames.addProperty("games_played", 30);
        JsonObject stats = new JsonObject();
        stats.add("HungerGames", hungerGames);
        profile.add("stats", stats);
        return profile;
    }

    private static GoStatsLeaderboardClient.Player player(String rankDisplay, String rankTag, int rankColor,
                                                          String rankPlusColor, String monthlyRankColor)
            throws Exception {
        Constructor<GoStatsLeaderboardClient.Player> ctor = GoStatsLeaderboardClient.Player.class
                .getDeclaredConstructor(int.class, String.class, String.class, String.class, String.class,
                        int.class, String.class, String.class, String.class, String.class, String.class,
                        String.class, boolean.class, long.class, long.class, long.class, long.class,
                        long.class, long.class, long.class, long.class, long.class, long.class, double.class);
        ctor.setAccessible(true);
        return ctor.newInstance(1, "0123456789abcdef0123456789abcdef", "TestPlayer",
                rankDisplay, rankTag, rankColor, rankPlusColor, monthlyRankColor,
                "2026-12-08T00:00:00Z", "2026-12-08T00:00:00Z", "", "", true,
                100L, 100L, 0L, 10L, 10L, 0L, 20L, 30L, 1000L, 3600L, 100.0D);
    }
}
