package me.napim.gomod.features;

import net.minecraft.client.Minecraft;

import java.io.File;
import java.util.ArrayList;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;

/** Screenshots from the vanilla {@code screenshots} folder (F2 captures). */
public final class PlayerScreenshotFiles {

    private PlayerScreenshotFiles() {}

    public static File getScreenshotsDir(Minecraft mc) {
        if (mc == null || mc.mcDataDir == null) {
            return null;
        }
        return new File(mc.mcDataDir, "screenshots");
    }

    public static File findLatest(Minecraft mc) {
        List<File> list = listRecent(mc, 1, null);
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * Newest-first list of image files in the screenshots folder.
     */
    public static List<File> listRecent(Minecraft mc, int maxCount, String nameFilterLower) {
        File dir = getScreenshotsDir(mc);
        if (dir == null || !dir.isDirectory()) {
            return Collections.emptyList();
        }
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) {
            return Collections.emptyList();
        }
        List<File> images = new ArrayList<File>();
        for (File f : files) {
            if (f == null || !f.isFile() || !isImageFile(f)) {
                continue;
            }
            if (nameFilterLower != null && !nameFilterLower.isEmpty()) {
                if (!f.getName().toLowerCase().contains(nameFilterLower)) {
                    continue;
                }
            }
            images.add(f);
        }
        Collections.sort(images, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        if (maxCount > 0 && images.size() > maxCount) {
            return new ArrayList<File>(images.subList(0, maxCount));
        }
        return images;
    }

    public static boolean isImageFile(File f) {
        if (f == null) {
            return false;
        }
        String n = f.getName().toLowerCase();
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp");
    }

    /** Incoming friend screenshots saved under {@code gomod123/shared_screenshots}. */
    public static File getSharedScreenshotsDir(Minecraft mc) {
        if (mc == null || mc.mcDataDir == null) {
            return null;
        }
        return new File(new File(mc.mcDataDir, "gomod123"), "shared_screenshots");
    }

    static File senderDirectory(File shared, String sender) {
        return new File(shared, "from_" + IncomingScreenshotManager.sanitizeSenderTag(sender));
    }

    /** New files have an explicit sender directory. Older files may identify the sender only in chat. */
    public static List<File> listSharedForFriend(Minecraft mc, String friendName, int maxCount) {
        File dir = getSharedScreenshotsDir(mc);
        if (dir == null || !dir.isDirectory() || friendName == null || friendName.trim().isEmpty()) {
            return Collections.emptyList();
        }
        return listSharedForFriend(dir, friendName.trim(), GomodSocialStore.getThread(friendName), maxCount);
    }

    static List<File> listSharedForFriend(File dir, String friendName, List<GomodSocialChat.Message> thread,
                                          int maxCount) {
        String sender = IncomingScreenshotManager.sanitizeSenderTag(friendName);
        List<File> images = new ArrayList<>();
        File senderDir = senderDirectory(dir, friendName);
        File[] owned = Files.isSymbolicLink(senderDir.toPath()) ? null : senderDir.listFiles();
        if (owned != null) {
            for (File f : owned) {
                if (f.isFile() && isImageFile(f) && !Files.isSymbolicLink(f.toPath())) images.add(f);
            }
        }
        File[] legacy = dir.listFiles();
        Set<String> confirmed = new HashSet<>();
        for (GomodSocialChat.Message message : thread) {
            if ("screenshot".equalsIgnoreCase(message.kind) && friendName.equalsIgnoreCase(message.from)) {
                confirmed.add(message.text);
            }
        }
        if (legacy != null) {
            for (File f : legacy) {
                String name = f.getName().toLowerCase(Locale.ROOT);
                if (!name.startsWith(sender + "_") || !isImageFile(f) || !f.isFile()
                        || Files.isSymbolicLink(f.toPath())) continue;
                // With several underscores the filename alone could describe two different players.
                if (confirmed.contains(f.getName()) || unambiguousLegacySender(name, sender)) images.add(f);
            }
        }
        Collections.sort(images, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        if (maxCount > 0 && images.size() > maxCount) {
            return new ArrayList<File>(images.subList(0, maxCount));
        }
        return images;
    }

    private static boolean unambiguousLegacySender(String name, String sender) {
        if (sender.indexOf('_') >= 0) return false;
        int nextSeparator = name.indexOf('_', sender.length() + 1);
        if (nextSeparator < 0) return true;
        // A date or other filename component containing punctuation cannot be part of a Minecraft IGN.
        return !name.substring(0, nextSeparator).matches("[a-z0-9_]{1,16}");
    }

    static File getSentScreenshotsDir() {
        return new File(ConfigManager.getGomodDataDirectory(), "sent_screenshots");
    }

    static String archiveSentScreenshot(File dir, String originalName, byte[] bytes) throws IOException {
        if (!isAttachmentName(originalName)) throw new IOException("Invalid screenshot filename");
        Files.createDirectories(dir.toPath());
        String id = UUID.randomUUID().toString();
        File parent = new File(dir, id);
        Files.createDirectory(parent.toPath());
        Files.write(new File(parent, originalName).toPath(), bytes);
        return id;
    }

    static File resolveSentScreenshot(File dir, String id, String fileName) {
        try {
            if (!UUID.fromString(id).toString().equals(id)) return null;
        } catch (IllegalArgumentException invalidId) {
            return null;
        }
        return resolveInDir(new File(dir, id), fileName);
    }

    /** Resolves the exact attachment, including filename-only entries saved by older clients. */
    public static File resolveChatScreenshotFile(Minecraft mc, String chatPeer, GomodSocialChat.Message message) {
        if (mc == null || message == null || !"screenshot".equalsIgnoreCase(message.kind)) {
            return null;
        }
        if (!message.screenshotArchiveId.isEmpty()) {
            return resolveSentScreenshot(getSentScreenshotsDir(), message.screenshotArchiveId, message.text);
        }
        boolean self = message.from.equalsIgnoreCase(GomodSocialPresence.sessionPlayerName(mc))
                || "You".equals(message.from);
        if (self) {
            return resolveInDir(getScreenshotsDir(mc), message.text);
        }
        if (chatPeer == null || chatPeer.trim().isEmpty()) {
            return null;
        }
        File shared = getSharedScreenshotsDir(mc);
        if (shared == null) return null;
        File senderDir = senderDirectory(shared, message.from);
        File file = Files.isSymbolicLink(senderDir.toPath()) ? null : resolveInDir(senderDir, message.text);
        return file != null ? file : resolveInDir(shared, message.text);
    }

    static File resolveInDir(File dir, String fileName) {
        if (dir == null || !isAttachmentName(fileName)) {
            return null;
        }
        File exact = new File(dir, fileName);
        return isImageFile(exact) && exact.isFile() ? exact : null;
    }

    private static boolean isAttachmentName(String fileName) {
        return fileName != null && !fileName.isEmpty() && !".".equals(fileName) && !"..".equals(fileName)
                && fileName.indexOf('/') < 0 && fileName.indexOf('\\') < 0 && fileName.indexOf(':') < 0;
    }
}
