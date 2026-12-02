package me.napim.gomod.updater;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;

/**
 * Standalone shutdown helper. Verifies a destination-local copy before replacing the running
 * mod and preserves the previous JAR if publishing a new versioned filename fails.
 */
public final class GomodUpdateSwapper {

    private static final long DEFAULT_TIMEOUT_MS = 45_000L;
    private static final long DEFAULT_POLL_MS = 250L;

    private GomodUpdateSwapper() {}

    public static void main(String[] args) {
        if (args == null || args.length < 3) {
            return;
        }
        File oldJar = new File(args[0]);
        File targetNewJar = new File(args[1]);
        File stagedNewJar = new File(args[2]);
        String expectedSha256 = args.length >= 4 && args[3] != null ? args[3].trim() : "";

        boolean ok = performSwap(oldJar, targetNewJar, stagedNewJar, expectedSha256,
                DEFAULT_TIMEOUT_MS, DEFAULT_POLL_MS, args.length >= 5 ? args[4] : "");
        writeStatus(stagedNewJar.getParentFile(),
                (ok ? "OK" : "FAILED") + " old=" + oldJar.getName() + " new=" + targetNewJar.getName());
    }

    /**
     * Performs the lock-aware swap. Exposed package/public for unit testing without spawning a JVM.
     */
    public static boolean performSwap(File oldJar,
                                      File targetNewJar,
                                      File stagedNewJar,
                                      String expectedSha256,
                                      long timeoutMs,
                                      long pollMs) {
        return performSwap(oldJar, targetNewJar, stagedNewJar, expectedSha256, timeoutMs, pollMs, "");
    }

    private static boolean performSwap(File oldJar, File target, File staged, String expectedSha,
                                       long timeoutMs, long pollMs, String expectedOldSha) {
        if (oldJar == null || target == null || staged == null || !staged.isFile() || staged.length() == 0) {
            return false;
        }
        Path replacement = null;
        try {
            File dir = target.getCanonicalFile().getParentFile();
            if (dir == null || !dir.equals(oldJar.getCanonicalFile().getParentFile())) return false;
            String sha = expectedSha == null || expectedSha.isEmpty() ? sha256Hex(staged) : expectedSha;
            replacement = Files.createTempFile(dir.toPath(), ".gomod-update-", ".tmp");
            copyFile(staged, replacement.toFile());
            if (sha.isEmpty() || !sha.equalsIgnoreCase(sha256Hex(replacement.toFile()))) return false;

            // Keep the lock file across runs so every helper locks the same inode.
            try (FileChannel channel = FileChannel.open(dir.toPath().resolve(".gomod-update.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 FileLock lock = channel.lock()) {
                boolean sameName = oldJar.getCanonicalFile().equals(target.getCanonicalFile());
                if (!oldJar.isFile()) return target.isFile() && sha.equalsIgnoreCase(sha256Hex(target));
                if (!expectedOldSha.isEmpty() && !expectedOldSha.equalsIgnoreCase(sha256Hex(oldJar))) {
                    return sameName && sha.equalsIgnoreCase(sha256Hex(target));
                }
                if (!sameName && target.exists()) return false;
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(timeoutMs);
                if (sameName) {
                    moveWhenReleased(replacement.toFile(), target, deadline, pollMs);
                } else {
                    File backup = Files.createTempFile(dir.toPath(), ".gomod-rollback-", ".bak").toFile();
                    try {
                        copyFile(oldJar, backup);
                        String originalSha = expectedOldSha.isEmpty() ? sha256Hex(oldJar) : expectedOldSha;
                        if (originalSha.isEmpty() || !originalSha.equalsIgnoreCase(sha256Hex(backup))) {
                            throw new IOException("Could not verify the rollback copy");
                        }
                        // Install at the active name first so an interrupted helper still leaves a loadable JAR.
                        moveWhenReleased(replacement.toFile(), oldJar, deadline, pollMs);
                    } catch (IOException beforeInstall) {
                        backup.delete();
                        throw beforeInstall;
                    }
                    try {
                        Files.move(oldJar.toPath(), target.toPath());
                    } catch (IOException renameFailed) {
                        // Keep the verified backup if the rollback itself is blocked.
                        if (sha.equalsIgnoreCase(sha256Hex(oldJar))) moveReplace(backup, oldJar);
                        throw renameFailed;
                    }
                    backup.delete();
                }
                return true;
            }
        } catch (IOException | java.nio.channels.OverlappingFileLockException failure) {
            return false;
        } finally {
            if (replacement != null) replacement.toFile().delete();
        }
    }

    private static void moveWhenReleased(File source, File dest, long deadline, long pollMs) throws IOException {
        while (true) {
            try {
                moveReplace(source, dest);
                return;
            } catch (IOException busy) {
                if (busy instanceof java.nio.file.AtomicMoveNotSupportedException || System.nanoTime() >= deadline) {
                    throw busy;
                }
                try {
                    Thread.sleep(Math.max(25L, pollMs));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException(interrupted);
                }
            }
        }
    }

    private static void copyFile(File source, File dest) throws IOException {
        try (FileInputStream in = new FileInputStream(source);
             FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.getFD().sync();
        }
    }

    private static void moveReplace(File source, File dest) throws IOException {
        Files.move(source.toPath(), dest.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    public static String sha256Hex(File file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[32768];
            try (FileInputStream in = new FileInputStream(file)) {
                int n;
                while ((n = in.read(buf)) != -1) {
                    digest.update(buf, 0, n);
                }
            }
            char[] hex = "0123456789abcdef".toCharArray();
            byte[] bytes = digest.digest();
            char[] out = new char[bytes.length * 2];
            for (int i = 0; i < bytes.length; i++) {
                int v = bytes[i] & 0xff;
                out[i * 2] = hex[v >>> 4];
                out[i * 2 + 1] = hex[v & 0x0f];
            }
            return new String(out);
        } catch (Throwable t) {
            return "";
        }
    }

    private static void writeStatus(File dir, String text) {
        if (dir == null) {
            return;
        }
        try {
            if (!dir.exists()) {
                dir.mkdirs();
            }
            try (OutputStreamWriter writer = new OutputStreamWriter(
                    new FileOutputStream(new File(dir, "last-swap.txt")), StandardCharsets.UTF_8)) {
                writer.write(text);
                writer.write('\n');
            }
        } catch (Throwable ignored) {}
    }
}
