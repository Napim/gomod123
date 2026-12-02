package me.napim.gomod.features;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class PlayerQueuerConfigTest {

    @Test
    public void restoresSavedEnabledStateAndTargetsFromTheProfileFile() throws Exception {
        File config = File.createTempFile("gomod-player-queuer", ".json");
        try {
            write(config, "{"
                    + "\"enabled\":true,"
                    + "\"players\":[\"TargetOne\"],"
                    + "\"excludePlayers\":[\"DodgeOne\"],"
                    + "\"deathTrackPlayers\":[\"DeathOne\"],"
                    + "\"glowDisabledPlayers\":[\"TargetOne\"],"
                    + "\"requireAllInclude\":false,\"requireAllExclude\":false,"
                    + "\"includeAllNicks\":false,\"includeWlrRange\":false,\"includeWlrThreshold\":0.85,"
                    + "\"excludeAllNicks\":false,\"excludeWlrRange\":false,\"excludeWlrThreshold\":0.85,"
                    + "\"tabCheckDelayAfter3sSeconds\":1.25}");

            PlayerQueuer.loadConfig(config);

            assertTrue(PlayerQueuer.isEnabled());
            assertEquals(Collections.singletonList("targetone"), PlayerQueuer.getTargets());
            assertEquals(Collections.singletonList("dodgeone"), PlayerQueuer.getExcludeTargets());
            assertEquals(Collections.singletonList("deathone"), PlayerQueuer.getDeathTrackPlayers());
            assertFalse(PlayerQueuer.isPlayerGlowEnabled("TargetOne"));
            assertEquals(1.25F, PlayerQueuer.getTabCheckDelayAfter3Seconds(), 0.001F);
        } finally {
            write(config, "{"
                    + "\"enabled\":false,\"players\":[],\"excludePlayers\":[],"
                    + "\"deathTrackPlayers\":[],\"glowDisabledPlayers\":[],"
                    + "\"requireAllInclude\":false,\"requireAllExclude\":false,"
                    + "\"includeAllNicks\":false,\"includeWlrRange\":false,\"includeWlrThreshold\":0.85,"
                    + "\"includeWlrMin\":0.85,\"includeWlrMax\":0.85,"
                    + "\"excludeAllNicks\":false,\"excludeWlrRange\":false,\"excludeWlrThreshold\":0.85,"
                    + "\"excludeWlrMin\":0.85,\"excludeWlrMax\":0.85,"
                    + "\"tabCheckDelayAfter3sSeconds\":1.5}");
            PlayerQueuer.loadConfig(config);
            Files.deleteIfExists(config.toPath());
        }
    }

    private static void write(File file, String json) throws Exception {
        Files.write(file.toPath(), json.getBytes(StandardCharsets.UTF_8));
    }
}
