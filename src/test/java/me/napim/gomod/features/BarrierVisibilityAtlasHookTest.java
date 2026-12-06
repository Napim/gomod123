package me.napim.gomod.features;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;

public class BarrierVisibilityAtlasHookTest {
    @Test
    public void repeatedUploadFailuresAreLoggedOnce() throws Exception {
        String error = "glTexSubImage2D returned GL error 0x502";
        Method failed = BarrierVisibilityAtlasHook.class.getDeclaredMethod("failed", String.class);
        failed.setAccessible(true);
        PrintStream originalOut = System.out;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PrintStream captured = new PrintStream(output)) {
            System.setOut(captured);
            BarrierVisibilityAtlasHook.invalidateSavedStyleApplication();
            for (int attempt = 0; attempt < 20; attempt++) {
                failed.invoke(null, error);
            }
            assertEquals(error, BarrierVisibilityAtlasHook.getLastUploadError());
            long failures = Arrays.stream(output.toString().split("\\R"))
                    .filter(line -> line.contains("[gomod][barrier-atlas] applyStyleNow failed"))
                    .count();
            assertEquals(1, failures);
        } finally {
            System.setOut(originalOut);
            BarrierVisibilityAtlasHook.invalidateSavedStyleApplication();
        }
    }
}
