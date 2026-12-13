package me.napim.gomod.features;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class BlockVisibilityTest {

    private static final String[] CONFIG_FIELDS = {
            "loaded",
            "loadedFromCorruptConfig",
            "barrierVisibilityEnabled",
            "barrierVisibilityKeyCode",
            "barrierVisibilityStyle",
            "barrierOutlineThickness",
            "barrierOutlineColorArgb",
            "barrierVisibilityRangeEnabled",
            "barrierVisibilityRange",
            "barrierVisibilityOpacityPercent",
            "barrierVisibilityShowAtCursor",
            "barrierVisibilityAimedOnly",
            "barrierBlocksShownInCages",
            "glassVisibilityEnabled",
            "glassVisibilityKeyCode",
            "glassVisibilityStyle",
            "glassOutlineThickness",
            "glassOutlineColorArgb",
            "glassVisibilityRangeEnabled",
            "glassVisibilityRange",
            "glassVisibilityOpacityPercent",
            "glassVisibilityShowAtCursor",
            "glassVisibilityAimedOnly"
    };

    private final Map<String, Object> savedValues = new LinkedHashMap<String, Object>();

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
    public void isolateConfig() throws Exception {
        savedValues.clear();
        for (String name : CONFIG_FIELDS) {
            Field f = ConfigManager.class.getDeclaredField(name);
            f.setAccessible(true);
            savedValues.put(name, f.get(null));
        }
        setStatic("loaded", true);
        setStatic("loadedFromCorruptConfig", true);
    }

    @After
    public void restoreConfig() throws Exception {
        for (Map.Entry<String, Object> entry : savedValues.entrySet()) {
            setStatic(entry.getKey(), entry.getValue());
        }
    }

    private static void setStatic(String name, Object value) throws Exception {
        Field f = ConfigManager.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(null, value);
    }

    @Test
    public void barrierAndGlassConfigsAndKeycodesAreIndependent() {
        ConfigManager.setBarrierVisibilityEnabled(true);
        ConfigManager.setGlassVisibilityEnabled(false);
        assertTrue(ConfigManager.isBarrierVisibilityEnabled());
        assertFalse(ConfigManager.isGlassVisibilityEnabled());

        ConfigManager.setBarrierVisibilityKeyCode(48);
        ConfigManager.setGlassVisibilityKeyCode(34);
        assertEquals(48, ConfigManager.getBarrierVisibilityKeyCode());
        assertEquals(34, ConfigManager.getGlassVisibilityKeyCode());

        ConfigManager.setBarrierVisibilityStyle(BarrierVisibilityStyles.OUTLINE);
        ConfigManager.setGlassVisibilityStyle(BarrierVisibilityStyles.FULL);
        assertEquals(BarrierVisibilityStyles.OUTLINE, ConfigManager.getBarrierVisibilityStyle());
        assertEquals(BarrierVisibilityStyles.FULL, ConfigManager.getGlassVisibilityStyle());

        ConfigManager.setBarrierVisibilityRangeEnabled(false);
        ConfigManager.setGlassVisibilityRangeEnabled(true);
        assertFalse(ConfigManager.isBarrierVisibilityRangeEnabled());
        assertTrue(ConfigManager.isGlassVisibilityRangeEnabled());

        ConfigManager.setBarrierVisibilityShowAtCursor(false);
        ConfigManager.setGlassVisibilityShowAtCursor(true);
        assertFalse(ConfigManager.isBarrierVisibilityShowAtCursor());
        assertTrue(ConfigManager.isGlassVisibilityShowAtCursor());

        ConfigManager.setBarrierVisibilityAimedOnly(true);
        ConfigManager.setGlassVisibilityAimedOnly(false);
        assertTrue(ConfigManager.isBarrierVisibilityAimedOnly());
        assertFalse(ConfigManager.isGlassVisibilityAimedOnly());

        ConfigManager.setBarrierOutlineColorArgb(0xFFFF0000);
        ConfigManager.setGlassOutlineColorArgb(0xFFFFFFFF);
        assertEquals(0xFFFF0000, ConfigManager.getBarrierOutlineColorArgb());
        assertEquals(0xFFFFFFFF, ConfigManager.getGlassOutlineColorArgb());
    }

    @Test
    public void glassConfigValuesAreClampedToBounds() {
        ConfigManager.setGlassVisibilityRange(-5);
        assertEquals(ConfigManager.BARRIER_RANGE_MIN, ConfigManager.getGlassVisibilityRange());
        ConfigManager.setGlassVisibilityRange(999);
        assertEquals(ConfigManager.BARRIER_RANGE_MAX, ConfigManager.getGlassVisibilityRange());

        ConfigManager.setGlassVisibilityOpacityPercent(0);
        assertEquals(ConfigManager.BARRIER_OPACITY_MIN, ConfigManager.getGlassVisibilityOpacityPercent());
        ConfigManager.setGlassVisibilityOpacityPercent(250);
        assertEquals(ConfigManager.BARRIER_OPACITY_MAX, ConfigManager.getGlassVisibilityOpacityPercent());

        ConfigManager.setGlassOutlineThickness(0);
        assertEquals(BarrierVisibilityStyles.MIN_OUTLINE_THICKNESS, ConfigManager.getGlassOutlineThickness());
        ConfigManager.setGlassOutlineThickness(99);
        assertEquals(BarrierVisibilityStyles.MAX_OUTLINE_THICKNESS, ConfigManager.getGlassOutlineThickness());
    }

    @Test
    public void glassBaseImagePreservesWhiteVanillaTintsNonWhiteAndOutlines() {
        BufferedImage src = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        int borderPixel = 0xFFC0DDE8;
        for (int x = 0; x < 16; x++) {
            src.setRGB(x, 0, borderPixel);
        }
        src.setRGB(8, 8, 0x00000000);

        BufferedImage unmodified = BarrierVisibilityAtlasHook.buildGlassBaseImageFromSource(
                src, BarrierVisibilityStyles.FULL, 16, 16, 1, 0xFFFFFFFF);
        assertNotNull(unmodified);
        assertEquals(borderPixel, unmodified.getRGB(0, 0));
        assertEquals(0, (unmodified.getRGB(8, 8) >>> 24) & 0xFF);

        BufferedImage tinted = BarrierVisibilityAtlasHook.buildGlassBaseImageFromSource(
                src, BarrierVisibilityStyles.FULL, 16, 16, 1, 0xFF00FF00);
        assertNotNull(tinted);
        assertNotEquals(borderPixel, tinted.getRGB(0, 0));
        assertEquals(0xFF, (tinted.getRGB(0, 0) >>> 24) & 0xFF);
        assertEquals(0, (tinted.getRGB(8, 8) >>> 24) & 0xFF);

        BufferedImage outlined = BarrierVisibilityAtlasHook.buildGlassBaseImageFromSource(
                src, BarrierVisibilityStyles.OUTLINE, 16, 16, 2, 0xFF3366FF);
        assertNotNull(outlined);
        assertEquals(0xFF3366FF, outlined.getRGB(1, 1));
        assertEquals(0x00000000, outlined.getRGB(8, 8));
    }
}
