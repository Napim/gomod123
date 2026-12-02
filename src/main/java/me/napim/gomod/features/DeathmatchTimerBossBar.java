package me.napim.gomod.features;

import me.napim.gomod.gui.GomodHudEditorGUI;
import me.napim.gomod.util.GameContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.weavemc.loader.api.event.RenderGameOverlayEvent;
import net.weavemc.loader.api.event.SubscribeEvent;

import java.awt.Rectangle;
import java.util.Locale;

/**
 * Displays the Blitz Deathmatch {@code Game End: MM:SS} sidebar countdown as a configurable
 * Ender Dragon boss bar once remaining time reaches the configured threshold (default 30s),
 * independent of Lunar Client's Bossbar module settings or vanilla {@code BossStatus}.
 */
public final class DeathmatchTimerBossBar {

    public static final int MIN_THRESHOLD_SECONDS = 5;
    public static final int MAX_THRESHOLD_SECONDS = 60;
    public static final int DEFAULT_THRESHOLD_SECONDS = 30;
    private static final long URGENT_DECIMAL_THRESHOLD_MS = 10_000L;
    private static final long SAME_SECOND_LAG_CLAMP_MS = 950L;
    private static final int OWNED_STATUS_BAR_TIME = 5;
    private static final int BOSS_BAR_WIDTH = 182;
    private static final int BOSS_BAR_HEIGHT = 5;
    private static final int BAR_OFFSET_Y = 10;

    private static final String COLOR_GOLD = "\u00a76";
    private static final String COLOR_YELLOW = "\u00a7e";
    private static final String COLOR_RED = "\u00a7c";
    private static final String COLOR_WHITE = "\u00a7f";
    private static final String FORMAT_BOLD = "\u00a7l";

    private static final Gui DRAW_HELPER = new Gui() {};

    interface BossBarSink {
        void apply(String bossName, float healthScale, int statusBarTime, boolean hasColorModifier);
        void clear();
    }

    private static volatile String activeBossName;
    private static volatile float activeHealthScale;
    private static volatile boolean activeVisible;

    private static final BossBarSink RENDER_SINK = new BossBarSink() {
        @Override
        public void apply(String bossName, float healthScale, int statusBarTime, boolean hasColorModifier) {
            activeBossName = bossName;
            activeHealthScale = healthScale;
            activeVisible = bossName != null && statusBarTime > 0;
        }

        @Override
        public void clear() {
            activeVisible = false;
            activeBossName = null;
            activeHealthScale = 0.0F;
        }
    };

    private static final Tracker TRACKER = new Tracker();
    private static boolean owningBossBar = false;

    @SubscribeEvent
    public void onRenderOverlayPost(RenderGameOverlayEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        updateBossStatus(mc, System.currentTimeMillis());
        renderForcedBossBar(mc);
    }

    /** Keeps BossBar state clean on world unload, disconnect, or when overlay rendering is paused. */
    public static void clientTick(Minecraft mc) {
        updateBossStatus(mc, System.currentTimeMillis());
    }

    /** Clears an owned boss bar immediately when the module is disabled or its threshold changes. */
    public static void onSettingChanged() {
        updateBossStatus(Minecraft.getMinecraft(), System.currentTimeMillis());
    }

    static void resetForTests(BossBarSink sink) {
        TRACKER.reset();
        clearOwnedBossBar(sink);
    }

    private static void updateBossStatus(Minecraft mc, long nowMs) {
        if (mc == null || mc.theWorld == null || !ConfigManager.isDeathmatchTimerBossBarEnabled()) {
            TRACKER.reset();
            clearOwnedBossBar(RENDER_SINK);
            return;
        }
        long parsedMs = GameContext.parseBlitzSidebarGameEndRemainingMs(mc);
        int thresholdSeconds = ConfigManager.getDeathmatchTimerBossBarThresholdSeconds();
        updateFromParsedSidebar(mc.theWorld, true, parsedMs, thresholdSeconds, nowMs, RENDER_SINK);
    }

    private static void renderForcedBossBar(Minecraft mc) {
        String bossName = activeBossName;
        if (!activeVisible || bossName == null || mc == null || mc.theWorld == null
                || mc.thePlayer == null || mc.fontRendererObj == null
                || mc.gameSettings == null || mc.gameSettings.hideGUI
                || mc.currentScreen instanceof GomodHudEditorGUI) {
            return;
        }
        drawBossBar(mc, bossName, activeHealthScale);
    }

    public static void renderHudEditorPreview(Minecraft mc) {
        int thresholdSeconds = ConfigManager.getDeathmatchTimerBossBarThresholdSeconds();
        long remainingMs = thresholdSeconds * 750L;
        drawBossBar(mc, formatBossBarText(remainingMs), computeHealthScale(remainingMs, thresholdSeconds));
    }

    public static Rectangle getHudBounds(ScaledResolution resolution) {
        int screenWidth = resolution.getScaledWidth();
        int screenCenterX = screenWidth / 2;
        int barHalfWidth = BOSS_BAR_WIDTH / 2;
        int horizontalTravel = Math.max(0, screenCenterX - barHalfWidth);
        int offsetX = Math.max(-horizontalTravel, Math.min(
                screenWidth < BOSS_BAR_WIDTH ? 0 : screenWidth - screenCenterX - barHalfWidth,
                ConfigManager.getDeathmatchTimerHudOffsetCenterX()));
        int height = BAR_OFFSET_Y + BOSS_BAR_HEIGHT;
        int top = Math.max(0, Math.min(resolution.getScaledHeight() - height, ConfigManager.getDeathmatchTimerHudPosY()));
        return new Rectangle(screenCenterX + offsetX - barHalfWidth, top, BOSS_BAR_WIDTH, height);
    }

    private static void drawBossBar(Minecraft mc, String bossName, float healthScale) {
        Rectangle bounds = getHudBounds(new ScaledResolution(mc));
        int centerX = bounds.x + bounds.width / 2;
        int barY = bounds.y + BAR_OFFSET_Y;
        int fillW = Math.max(0, Math.min(BOSS_BAR_WIDTH,
                (int) (healthScale * (float) (BOSS_BAR_WIDTH + 1))));

        GlStateManager.pushMatrix();
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.enableAlpha();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager().bindTexture(Gui.icons);
        DRAW_HELPER.drawTexturedModalRect(bounds.x, barY, 0, 74, BOSS_BAR_WIDTH, BOSS_BAR_HEIGHT);
        DRAW_HELPER.drawTexturedModalRect(bounds.x, barY, 0, 74, BOSS_BAR_WIDTH, BOSS_BAR_HEIGHT);
        if (fillW > 0) {
            DRAW_HELPER.drawTexturedModalRect(bounds.x, barY, 0, 79, fillW, BOSS_BAR_HEIGHT);
        }
        int textX = centerX - mc.fontRendererObj.getStringWidth(bossName) / 2;
        mc.fontRendererObj.drawStringWithShadow(bossName, textX, bounds.y, 0xFFFFFF);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.disableBlend();
        GlStateManager.popMatrix();
    }

    /**
     * Evaluates a parsed sidebar countdown and updates the boss bar sink when active.
     * Package-private for deterministic unit tests without a live Minecraft world.
     */
    static boolean updateFromParsedSidebar(Object world, boolean enabled, long parsedSidebarMs,
                                           int thresholdSeconds, long nowMs, BossBarSink sink) {
        DisplayState state = TRACKER.step(world, enabled, parsedSidebarMs, thresholdSeconds, nowMs);
        if (state == null) {
            clearOwnedBossBar(sink);
            return false;
        }
        sink.apply(state.bossName, state.healthScale, OWNED_STATUS_BAR_TIME, true);
        owningBossBar = true;
        return true;
    }

    private static void clearOwnedBossBar(BossBarSink sink) {
        if (!owningBossBar) {
            return;
        }
        if (sink != null) {
            sink.clear();
        }
        owningBossBar = false;
    }

    public static String formatBossBarText(long remainingMs) {
        long clampedMs = Math.max(0L, remainingMs);
        String timeText = formatCountdownDisplay(clampedMs);
        if (clampedMs <= URGENT_DECIMAL_THRESHOLD_MS) {
            return COLOR_RED + FORMAT_BOLD + "Game End: "
                    + COLOR_WHITE + FORMAT_BOLD + timeText;
        }
        return COLOR_GOLD + "Game End: " + COLOR_YELLOW + timeText;
    }

    public static float computeHealthScale(long remainingMs, int thresholdSeconds) {
        long thresholdMs = Math.max(1L, thresholdSeconds * 1000L);
        float raw = (float) Math.max(0L, remainingMs) / (float) thresholdMs;
        if (raw < 0.0F) {
            return 0.0F;
        }
        return Math.min(1.0F, raw);
    }

    static String formatCountdownDisplay(long remainingMs) {
        if (remainingMs > URGENT_DECIMAL_THRESHOLD_MS) {
            return formatMmSs(remainingMs);
        }
        return formatTenthsSeconds(remainingMs);
    }

    private static String formatMmSs(long millis) {
        long totalSeconds = Math.max(0L, (millis + 999L) / 1000L);
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        return String.format(Locale.ROOT, "%d:%02d", minutes, seconds);
    }

    private static String formatTenthsSeconds(long remainingMs) {
        double secs = Math.max(0.0D, remainingMs / 1000.0D);
        secs = Math.round(secs * 10.0D) / 10.0D;
        return String.format(Locale.ROOT, "%.1fs", secs);
    }

    static final class DisplayState {
        final String bossName;
        final float healthScale;
        final long remainingMs;

        DisplayState(String bossName, float healthScale, long remainingMs) {
            this.bossName = bossName;
            this.healthScale = healthScale;
            this.remainingMs = remainingMs;
        }
    }

    static final class Tracker {
        private Object lastWorld;
        private long lastSidebarMs = -1L;
        private long lastStepWallMs = 0L;

        void reset() {
            lastWorld = null;
            lastSidebarMs = -1L;
            lastStepWallMs = 0L;
        }

        DisplayState step(Object world, boolean enabled, long parsedSidebarMs, int thresholdSeconds, long nowMs) {
            if (world == null || !enabled) {
                reset();
                return null;
            }
            if (world != lastWorld) {
                lastWorld = world;
                lastSidebarMs = -1L;
                lastStepWallMs = 0L;
            }
            if (parsedSidebarMs < 0L) {
                lastSidebarMs = -1L;
                lastStepWallMs = 0L;
                return null;
            }
            if (parsedSidebarMs != lastSidebarMs) {
                lastSidebarMs = parsedSidebarMs;
                lastStepWallMs = nowMs;
            }
            int clampedThreshold = Math.max(MIN_THRESHOLD_SECONDS, Math.min(MAX_THRESHOLD_SECONDS, thresholdSeconds));
            long thresholdMs = clampedThreshold * 1000L;
            if (parsedSidebarMs > thresholdMs) {
                return null;
            }
            long remainingMs;
            if (parsedSidebarMs <= 0L) {
                remainingMs = 0L;
            } else {
                long elapsed = Math.max(0L, nowMs - lastStepWallMs);
                long floorMs = Math.max(0L, parsedSidebarMs - SAME_SECOND_LAG_CLAMP_MS);
                remainingMs = Math.max(floorMs, parsedSidebarMs - elapsed);
            }
            float healthScale = computeHealthScale(remainingMs, clampedThreshold);
            String text = formatBossBarText(remainingMs);
            return new DisplayState(text, healthScale, remainingMs);
        }
    }
}
