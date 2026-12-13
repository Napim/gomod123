package me.napim.gomod.features;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class KillCounterAutoScanPersistenceTest {
    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void newClientReadsTheChoiceWithoutWaitingForTheDebouncedSave() throws Exception {
        Path home = temporaryFolder.getRoot().toPath();
        writeScanMode(home.resolve(".minecraft/gomod123/gomodConfig.json"), "CAGES_OPEN", true);

        runClient(home, "choose");
        runClient(home, "read");
    }

    @Test
    public void saveBeforeFirstLoadPreservesScanChoice() throws Exception {
        Path home = temporaryFolder.getRoot().toPath();
        writeScanMode(home.resolve(".minecraft/gomod123/gomodConfig.json"), "PLAYERS_JOIN", false);
        runClient(home, "early-save");
        runClient(home, "read");
    }

    @Test
    public void offSurvivesEarlySaveAndRestart() throws Exception {
        Path home = temporaryFolder.getRoot().toPath();
        writeScanMode(home.resolve(".minecraft/gomod123/gomodConfig.json"), "PLAYERS_JOIN", false);
        runClient(home, "choose-off");
        runClient(home, "early-save-off");
    }

    @Test
    public void secondStartupLoadPreservesChoiceWhileSaveIsDeferred() throws Exception {
        Path home = temporaryFolder.getRoot().toPath();
        Path config = home.resolve(".minecraft/gomod123/gomodConfig.json");
        writeScanMode(config, "CAGES_OPEN", true);
        runClient(home, "busy");
        runClient(home, "read");
        assertTrue(new JsonParser().parse(new String(Files.readAllBytes(config),
                StandardCharsets.UTF_8)).getAsJsonObject().get("hideChestGifts").getAsBoolean());
    }

    @Test
    public void explicitlyReselectingTheLoadedModeReplacesAnOlderChoiceOnDisk() throws Exception {
        Path home = temporaryFolder.getRoot().toPath();
        writeScanMode(home.resolve(".minecraft/gomod123/gomodConfig.json"), "PLAYERS_JOIN", false);

        runClient(home, "reselect");
        runClient(home, "read");
    }

    @Test
    public void explicitProfileReloadStillReadsReplacementConfig() throws Exception {
        Path home = temporaryFolder.getRoot().toPath();
        writeScanMode(home.resolve(".minecraft/gomod123/gomodConfig.json"), "PLAYERS_JOIN", false);
        runClient(home, "profile-off");
    }

    private static void writeScanMode(Path config, String mode, boolean cages) throws Exception {
        Files.createDirectories(config.getParent());
        JsonObject settings = new JsonObject();
        settings.addProperty("killCounterAutoScanMode", mode);
        settings.addProperty("killCounterAutoKeAll", cages);
        Files.write(config, settings.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void runClient(Path home, String action) throws Exception {
        Set<String> classpath = new LinkedHashSet<>();
        for (ClassLoader loader = KillCounterAutoScanPersistenceTest.class.getClassLoader();
                loader instanceof URLClassLoader; loader = loader.getParent()) {
            for (URL url : ((URLClassLoader) loader).getURLs()) classpath.add(new File(url.toURI()).getPath());
        }
        classpath.add(System.getProperty("java.class.path"));
        List<String> command = new ArrayList<>();
        command.add(new File(System.getProperty("java.home"), "bin/java").getPath());
        command.add("-Duser.home=" + home);
        command.add("-cp");
        command.add(String.join(File.pathSeparator, classpath));
        command.add(KillCounterAutoScanPersistenceTest.class.getName());
        command.add(action);
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        builder.environment().put("APPDATA", home.toString());
        Process client = builder.start();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (InputStream stream = client.getInputStream()) {
            byte[] buffer = new byte[4096];
            for (int n; (n = stream.read(buffer)) != -1;) output.write(buffer, 0, n);
        }
        assertEquals(output.toString("UTF-8"), 0, client.waitFor());
    }

    public static void main(String[] args) throws Exception {
        Class.forName("net.minecraft.init.Bootstrap").getMethod("register").invoke(null);
        File config = ConfigManager.getGomodConfigFile();
        assertEquals(new File(System.getProperty("user.home"), ".minecraft/gomod123/gomodConfig.json")
                .getCanonicalFile(), config.getCanonicalFile());
        if (args[0].startsWith("early-save")) ConfigManager.saveConfigNow();
        ConfigManager.loadConfig();
        KillCounter.AutoScanMode expected = args[0].endsWith("-off")
                ? KillCounter.AutoScanMode.OFF : KillCounter.AutoScanMode.PLAYERS_JOIN;
        if ("profile-off".equals(args[0])) {
            assertEquals(KillCounter.AutoScanMode.PLAYERS_JOIN, KillCounter.getAutoScanMode());
            writeScanMode(config.toPath(), "OFF", false);
            ConfigManager.reloadConfigFromDisk();
        }
        if ("choose-off".equals(args[0])) {
            assertEquals(KillCounter.AutoScanMode.PLAYERS_JOIN, KillCounter.getAutoScanMode());
            assertEquals(expected, KillCounter.cycleAutoScanMode());
        }
        if ("busy".equals(args[0])) {
            try (java.io.RandomAccessFile file = new java.io.RandomAccessFile(
                    new File(config.getParentFile(), "gomodConfig.lock"), "rw");
                 java.nio.channels.FileLock lock = file.getChannel().lock()) {
                KillCounter.cycleAutoScanMode();
                ConfigManager.setHideChestGiftsEnabled(true);
                ConfigManager.loadConfig();
                assertTrue("Second startup load discarded a pending gift setting", ConfigManager.isHideChestGiftsEnabled());
            }
            ConfigManager.saveConfigNow();
        }
        if ("choose".equals(args[0])) {
            assertEquals(KillCounter.AutoScanMode.CAGES_OPEN, KillCounter.getAutoScanMode());
            assertEquals(KillCounter.AutoScanMode.PLAYERS_JOIN, KillCounter.cycleAutoScanMode());
        } else if ("reselect".equals(args[0])) {
            assertEquals(KillCounter.AutoScanMode.PLAYERS_JOIN, KillCounter.getAutoScanMode());
            ConfigManager.saveConfigNow();
            // A second client saves before this one re-selects its current mode.
            writeScanMode(config.toPath(), "CAGES_OPEN", true);
            KillCounter.setAutoScanMode(KillCounter.AutoScanMode.PLAYERS_JOIN);
        }
        assertEquals(expected, KillCounter.getAutoScanMode());
        JsonObject disk = new JsonParser().parse(new String(Files.readAllBytes(config.toPath()),
                StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(expected.getConfigValue(), disk.get("killCounterAutoScanMode").getAsString());
        assertFalse(disk.get("killCounterAutoKeAll").getAsBoolean());
    }
}
