package me.napim.gomod.features;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

public class GomodSocialScreenshotTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    @SuppressWarnings("unchecked")
    public void screenshotsSurviveRepeatedRelayRefreshAndReload() throws Exception {
        Field threadsField = GomodSocialStore.class.getDeclaredField("threads");
        threadsField.setAccessible(true);
        Map<String, List<GomodSocialChat.Message>> threads =
                (Map<String, List<GomodSocialChat.Message>>) threadsField.get(null);
        Map<String, List<GomodSocialChat.Message>> previousThreads = new LinkedHashMap<>(threads);
        File testStore = temp.newFile("social.json");
        try {
            threads.clear();
            String archiveId = UUID.randomUUID().toString();
            threads.put("friend", java.util.Arrays.asList(
                    new GomodSocialChat.Message(100, "Me", "sent.png", "screenshot", "", "", "", false, "", archiveId),
                    new GomodSocialChat.Message(300, "Friend", "received.png", "screenshot")));
            threads.put("otherfriend", java.util.Collections.singletonList(
                    new GomodSocialChat.Message(400, "Me", "only.png", "screenshot")));
            threads.put("stale", java.util.Collections.singletonList(
                    new GomodSocialChat.Message(500, "Stale", "old text", "text")));

            JsonObject message = new JsonObject();
            message.addProperty("ts", 200);
            message.addProperty("from", "Friend");
            message.addProperty("text", "Hello");
            JsonArray messages = new JsonArray();
            messages.add(message);
            JsonObject thread = new JsonObject();
            thread.addProperty("peer", "Friend");
            thread.add("messages", messages);
            JsonArray snapshot = new JsonArray();
            snapshot.add(thread);

            GomodSocialStore.replaceDirectThreadsFromService(snapshot, name -> name, testStore);
            GomodSocialStore.replaceDirectThreadsFromService(snapshot, name -> name, testStore);
            threads.clear();
            GomodSocialStore.load(testStore);

            List<GomodSocialChat.Message> restored = GomodSocialStore.getThread("Friend");
            assertEquals(3, restored.size());
            assertEquals("sent.png", restored.get(0).text);
            assertEquals(archiveId, restored.get(0).screenshotArchiveId);
            assertEquals("Hello", restored.get(1).text);
            assertEquals("received.png", restored.get(2).text);
            assertEquals(1, GomodSocialStore.getThread("OtherFriend").size());
            assertEquals(0, GomodSocialStore.getThread("Stale").size());
        } finally {
            threads.clear();
            threads.putAll(previousThreads);
        }
    }

    @Test
    public void galleryRequiresAnExactSenderForNewAndHistoricalScreenshots() throws Exception {
        File shared = temp.newFolder("shared");
        File alex = PlayerScreenshotFiles.senderDirectory(shared, "Alex");
        File alexOther = PlayerScreenshotFiles.senderDirectory(shared, "Alex_x");
        Files.createDirectory(alex.toPath());
        Files.createDirectory(alexOther.toPath());
        File owned = new File(alex, "alex_a_b.png");
        Files.write(owned.toPath(), new byte[]{1});
        Files.write(new File(alexOther, "alex_x_a.png").toPath(), new byte[]{2});
        for (String legacy : new String[] {"alex_beach.png", "alex_2026-10-10_10.00.png", "alex_x_a.png",
                "alex_a_b.png", "alexander_race.png", "sam_alex.png"}) {
            Files.write(new File(shared, legacy).toPath(), new byte[]{3});
        }
        List<File> files = PlayerScreenshotFiles.listSharedForFriend(shared, "Alex", java.util.Collections.singletonList(
                new GomodSocialChat.Message(100, "Alex", "alex_a_b.png", "screenshot")), 60);
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList(owned, new File(shared, "alex_a_b.png"),
                        new File(shared, "alex_beach.png"), new File(shared, "alex_2026-10-10_10.00.png"))),
                new java.util.HashSet<>(files));
    }

    @Test
    public void archivedSendsWithTheSameFilenameKeepTheirOriginalBytes() throws Exception {
        File original = temp.newFile("screenshot.png");
        File archive = temp.newFolder("sent");
        byte[] firstBytes = {1, 2, 3};
        byte[] secondBytes = {4, 5, 6};
        Files.write(original.toPath(), firstBytes);
        String first = PlayerScreenshotFiles.archiveSentScreenshot(archive, original.getName(), Files.readAllBytes(original.toPath()));
        Files.write(original.toPath(), secondBytes);
        String second = PlayerScreenshotFiles.archiveSentScreenshot(archive, original.getName(), Files.readAllBytes(original.toPath()));
        Files.delete(original.toPath());

        assertNotEquals(first, second);
        File firstCopy = PlayerScreenshotFiles.resolveSentScreenshot(archive, first, "screenshot.png");
        File secondCopy = PlayerScreenshotFiles.resolveSentScreenshot(archive, second, "screenshot.png");
        assertEquals("screenshot.png", firstCopy.getName());
        assertArrayEquals(firstBytes, Files.readAllBytes(firstCopy.toPath()));
        assertArrayEquals(secondBytes, Files.readAllBytes(secondCopy.toPath()));
        assertNull(PlayerScreenshotFiles.resolveSentScreenshot(archive, first, "missing.png"));
    }
}
