package me.napim.gomod.features;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;

public final class BlitzDetailedResultsTest {
    private final Map<Field, Boolean> previousConfig = new LinkedHashMap<>();

    @BeforeClass
    public static void bootstrapMinecraftRegistries() throws Exception {
        Class<?> bootstrap = Class.forName("net.minecraft.init.Bootstrap");
        try {
            bootstrap.getMethod("register").invoke(null);
        } catch (NoSuchMethodException e) {
            bootstrap.getMethod("func_151354_b").invoke(null);
        }
    }

    @Before
    public void enableDetailedResults() throws Exception {
        for (String name : Arrays.asList("loaded", "blitzExtendedResultsEnabled", "blitzExtendedResultsMorePositionsEnabled")) {
            Field field = field(ConfigManager.class, name);
            previousConfig.put(field, field.getBoolean(null));
            field.setBoolean(null, true);
        }
    }

    @After
    public void restoreConfig() throws Exception {
        for (Map.Entry<Field, Boolean> entry : previousConfig.entrySet()) {
            entry.getKey().setBoolean(null, entry.getValue());
        }
    }

    @Test
    public void showsOnePlacementWhenTwoSourcesDisplayTheSameIgn() throws Exception {
        Map<String, Integer> kills = new LinkedHashMap<>();
        kills.put("RecapIGN", 3);
        kills.put("SourceIGN", 3);
        kills.put("TrailingPlayer", 2);

        assertEquals(Arrays.asList(
                        "4th - [MVP++] RECAPIGN [BC] (Guardian X) - 3 Kills",
                        "5th - TrailingPlayer - 2 Kills"),
                placements("ThirdPlace", kills, Collections.singletonMap("sourceign", "Guardian X"),
                        Collections.singletonMap("sourceign", "\u00a76[MVP++] \u00a7dRECAPIGN \u00a76[BC]")));
    }

    @Test
    public void keepsHigherKillCountWhenAliasHasMoreDetails() throws Exception {
        Map<String, Integer> kills = new LinkedHashMap<>();
        kills.put("RecapIGN", 3);
        kills.put("SourceIGN", 2);
        kills.put("TrailingPlayer", 1);

        assertEquals(Arrays.asList("4th - RecapIGN - 3 Kills", "5th - TrailingPlayer - 1 Kill"),
                placements("ThirdPlace", kills, Collections.singletonMap("sourceign", "Guardian X"),
                        Collections.singletonMap("sourceign", "\u00a76[MVP++] RecapIGN")));
    }

    @Test
    public void skipsAliasThatWouldRepeatAnOfficialPlacement() throws Exception {
        Map<String, Integer> kills = new LinkedHashMap<>();
        kills.put("SourceIGN", 3);
        kills.put("TrailingPlayer", 2);

        assertEquals(Collections.singletonList("4th - TrailingPlayer - 2 Kills"),
                placements("RecapIGN", kills, Collections.emptyMap(),
                        Collections.singletonMap("sourceign", "\u00a76[MVP++] recapign \u00a76[BC]")));
    }

    @Test
    public void unrankedWinnerNickDoesNotInheritRealAccountRank() throws Exception {
        HypixelTabStatsRankCache.ingestSnapshot("864kd", "MVP++", "DARK_RED", "AQUA");
        try {
            BlitzSoloExtendedResults results = new BlitzSoloExtendedResults();
            Class<?> type = BlitzSoloExtendedResults.class;
            field(type, "resultHeaderAtMs").setLong(results, System.currentTimeMillis());

            Class<?> chatComponent = Class.forName("net.minecraft.util.IChatComponent");
            Constructor<?> text = Class.forName("net.minecraft.util.ChatComponentText").getConstructor(String.class);
            Constructor<?> chatPacket = Class.forName("net.minecraft.network.play.server.S02PacketChat")
                    .getConstructor(chatComponent);
            Class<?> receiveType = Class.forName("net.weavemc.loader.api.event.PacketEvent$Receive");
            Constructor<?> receive = receiveType.getConstructor(Class.forName("net.minecraft.network.Packet"));
            Method onChat = type.getMethod("onChat", receiveType);

            onChat.invoke(results, receive.newInstance(
                    chatPacket.newInstance(text.newInstance("Winner - MadLavaBoi (Baker X)"))));

            @SuppressWarnings("unchecked")
            Map<String, String> observed = (Map<String, String>) field(type, "observedFormattedNames").get(results);
            observed.put("864kd", "\u00a7b[MVP\u00a74++\u00a7b] \u00a7b864KD\u00a7r");

            Method formatPlayer = type.getDeclaredMethod("formatDeathmatchPlayerName", String.class);
            formatPlayer.setAccessible(true);
            String formatted = (String) formatPlayer.invoke(results, "MadLavaBoi");
            assertEquals("MadLavaBoi", formatted.replaceAll("(?i)\u00a7[0-9A-FK-OR]", ""));
        } finally {
            HypixelTabStatsRankCache.ingestSnapshot("864kd", "Default", "", "");
        }
    }

    @Test
    public void dedupesLocalRealIgnAndNickInDeathmatchPlayers() {
        List<String> deduped = BlitzSoloExtendedResults.dedupeDeathmatchPlayers(
                Arrays.asList("864KD", "MadLavaBoi", "Metriz_"),
                "864KD",
                "MadLavaBoi",
                (a, b) -> (a.equalsIgnoreCase("864KD") && b.equalsIgnoreCase("MadLavaBoi"))
                        || (a.equalsIgnoreCase("MadLavaBoi") && b.equalsIgnoreCase("864KD")));
        assertEquals(Arrays.asList("MadLavaBoi", "Metriz_"), deduped);

        List<String> dedupedByAliasOnly = BlitzSoloExtendedResults.dedupeDeathmatchPlayers(
                Arrays.asList("864KD", "MadLavaBoi", "Metriz_"),
                "864KD",
                null,
                (a, b) -> (a.equalsIgnoreCase("864KD") && b.equalsIgnoreCase("MadLavaBoi"))
                        || (a.equalsIgnoreCase("MadLavaBoi") && b.equalsIgnoreCase("864KD")));
        assertEquals(Arrays.asList("MadLavaBoi", "Metriz_"), dedupedByAliasOnly);
    }

    private static List<String> placements(String thirdPlaceName, Map<String, Integer> kills,
                                           Map<String, String> kits, Map<String, String> disguiseNames) throws Exception {
        BlitzSoloExtendedResults results = new BlitzSoloExtendedResults();
        Class<?> type = BlitzSoloExtendedResults.class;
        field(type, "resultHeaderAtMs").setLong(results, System.currentTimeMillis());
        field(type, "killSnapshot").set(results, kills);
        field(type, "kitSnapshot").set(results, kits);
        field(type, "remoteDisguiseNameSnapshot").set(results, disguiseNames);
        field(type, "formattedNameSnapshot").set(results, new HashMap<String, String>());
        Class<?> chatComponent = Class.forName("net.minecraft.util.IChatComponent");
        Constructor<?> text = Class.forName("net.minecraft.util.ChatComponentText").getConstructor(String.class);
        Constructor<?> chatPacket = Class.forName("net.minecraft.network.play.server.S02PacketChat")
                .getConstructor(chatComponent);
        Class<?> receiveType = Class.forName("net.weavemc.loader.api.event.PacketEvent$Receive");
        Constructor<?> receive = receiveType.getConstructor(Class.forName("net.minecraft.network.Packet"));
        Method onChat = type.getMethod("onChat", receiveType);
        for (String line : Arrays.asList(
                "Winning Team - [MVP++] RecapIGN (Guardian X)",
                "1st - FirstPlace (Knight X) - 4 Kills", "2nd - SecondPlace (Viking X) - 4 Kills",
                "3rd - [VIP] " + thirdPlaceName + " (Scout X) - 4 Kills")) {
            onChat.invoke(results, receive.newInstance(chatPacket.newInstance(text.newInstance(line))));
        }

        Object officialRows = field(type, "topThreeResultRows").get(results);
        Method format = type.getDeclaredMethod("formatExtraPlacementLines", List.class, officialRows.getClass());
        format.setAccessible(true);
        List<?> lines = (List<?>) format.invoke(results, field(type, "pendingRows").get(results), officialRows);
        List<String> plain = new ArrayList<>(lines.size());
        for (Object line : lines) {
            plain.add(((String) line).replaceAll("(?i)\u00a7[0-9A-FK-OR]", ""));
        }
        return plain;
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
