package me.napim.gomod.features;

import me.napim.gomod.gui.GomodHudEditorGUI;
import me.napim.gomod.util.GameContext;
import me.napim.gomod.util.GameContext.BlitzCountdown;
import me.napim.gomod.util.GameContext.BlitzEvent;
import me.napim.gomod.util.SidebarSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.boss.BossStatus;
import net.minecraft.scoreboard.Scoreboard;
import net.weavemc.loader.api.event.RenderGameOverlayEvent;
import net.weavemc.loader.api.event.SubscribeEvent;

import java.awt.Rectangle;

/** The nearest timed Blitz sidebar event, on the game bar or a movable extra bar. */
public final class DeathmatchTimerBossBar {

    public static final int MIN_THRESHOLD_SECONDS = 5;
    public static final int MAX_THRESHOLD_SECONDS = 60;
    public static final int ALWAYS = MAX_THRESHOLD_SECONDS + 1;
    public static final int DEFAULT_THRESHOLD_SECONDS = 30;
    private static final long URGENT_DECIMAL_THRESHOLD_MS = 10_000L;
    private static final long SAME_SECOND_LAG_CLAMP_MS = 950L;
    private static final long MONOTONIC_ORIGIN_NANOS = System.nanoTime();
    private static final int OWNED_STATUS_BAR_TIME = 5;
    private static final int BOSS_BAR_WIDTH = 182;
    private static final int BOSS_BAR_HEIGHT = 5;
    private static final int BAR_OFFSET_Y = 10;
    private static final int GAME_BAR_TEXT_GAP = 5;
    private static final int GAME_BAR_Y = 12;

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
    private static Object lastPolledWorld;
    private static Scoreboard lastPolledBoard;
    private static long lastPolledRevision = Long.MIN_VALUE;
    private static BlitzCountdown lastPolledCountdown;
    private static boolean settingsDirty = true;

    // Keep Lunar's own HUD layout active even between compass updates.
    private static final String EMPTY_TITLE = "\u00a7r  \u00a7r";
    private static String originalName;
    private static int originalTime;
    private static String borrowedName;
    private static float originalFill;
    private static float timerFill;
    private static boolean awaitingBossText;
    private static boolean drewTimerText;

    @SubscribeEvent
    public void onRenderOverlayPre(RenderGameOverlayEvent.Pre event) {
        restoreGameBar();
        drewTimerText = false;
        Minecraft mc = Minecraft.getMinecraft();
        refreshForRender(mc);
        awaitingBossText = canRender(mc) && ConfigManager.isDeathmatchTimerUseGameBar();
        if (awaitingBossText && !GomodFixes.isWeaveRuntime()) {
            borrowGameBar(activeHealthScale);
        }
    }

    static boolean matchesBossText(String text, String title) {
        if (title == null || title.isEmpty() || text == null || text.isEmpty()) return false;
        if (title == EMPTY_TITLE) return EMPTY_TITLE.equals(text) || "  ".equals(text);
        if (title.equals(text)) return !title.trim().isEmpty();
        if (title.indexOf('\u00a7') < 0 && text.indexOf('\u00a7') < 0) return false;
        String plain = net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(title);
        return !plain.trim().isEmpty() && plain.equals(net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(text));
    }

    // Draw in the title's current transform so Lunar's HUD scale and position apply to both lines.
    public static void afterBossText(FontRenderer font, String text, float x, float y) {
        if (!awaitingBossText || !matchesBossText(text, BossStatus.bossName)) return;
        awaitingBossText = false;
        String timer = activeBossName;
        if (timer == null) return;
        float left = x + (font.getStringWidth(text) - font.getStringWidth(timer)) / 2.0F;
        if (GomodFixes.isWeaveRuntime()) {
            Minecraft.getMinecraft().getTextureManager().bindTexture(Gui.icons);
            drawProgress(x + font.getStringWidth(text) / 2.0F, y + BAR_OFFSET_Y, activeHealthScale);
        }
        font.drawStringWithShadow(timer, left, y + textY(BAR_OFFSET_Y, true), 0xFFFFFF);
        drewTimerText = true;
    }

    static void borrowGameBar(float fill) {
        originalName = BossStatus.bossName;
        originalTime = BossStatus.statusBarTime;
        if (originalName == null || originalTime <= 0 || originalName.trim().isEmpty()) {
            BossStatus.bossName = EMPTY_TITLE;
            BossStatus.statusBarTime = OWNED_STATUS_BAR_TIME;
        }
        borrowedName = BossStatus.bossName;
        originalFill = BossStatus.healthScale;
        BossStatus.healthScale = timerFill = fill;
    }

    public static boolean keepLunarBossWidget(boolean lunarHasBars) {
        return lunarHasBars || isLunarTimerActive();
    }

    public static boolean showNativeLunarHealth(boolean lunarSetting) {
        return lunarSetting && !isLunarTimerActive();
    }

    public static float reserveLunarBossWidgetHeight(float nativeHeight, float rowHeight) {
        return lunarBossWidgetHeight(nativeHeight, rowHeight, isLunarTimerActive());
    }

    static float lunarBossWidgetHeight(float nativeHeight, float rowHeight, boolean timerActive) {
        return timerActive ? Math.max(nativeHeight, rowHeight) : nativeHeight;
    }

    private static boolean isLunarTimerActive() {
        return activeVisible && ConfigManager.isDeathmatchTimerUseGameBar()
                && canRender(Minecraft.getMinecraft());
    }

    /** Lunar supplies the widget origin even when its native list is empty. */
    public static void afterLunarBar(float x, float y, float width) {
        if (!isLunarTimerActive()) return;
        awaitingBossText = false;
        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer font = mc.fontRendererObj;
        String timer = activeBossName;
        if (timer == null || font == null) return;
        mc.getTextureManager().bindTexture(Gui.icons);
        drawProgress(x + width / 2.0F, y + 9, activeHealthScale);
        float left = x + (width - font.getStringWidth(timer)) / 2.0F;
        font.drawStringWithShadow(timer, left, y + textY(BAR_OFFSET_Y - 1, true), 0xFFFFFF);
        drewTimerText = true;
    }

    static boolean restoreGameBar() {
        if (borrowedName == null) return false;
        if (BossStatus.bossName == borrowedName && BossStatus.healthScale == timerFill) {
            BossStatus.healthScale = originalFill;
            if (borrowedName == EMPTY_TITLE) {
                BossStatus.bossName = originalName;
                BossStatus.statusBarTime = originalTime;
            }
        }
        borrowedName = null;
        originalName = null;
        return true;
    }

    @SubscribeEvent
    public void onRenderOverlayPost(RenderGameOverlayEvent.Post event) {
        awaitingBossText = false;
        restoreGameBar();
        Minecraft mc = Minecraft.getMinecraft();
        if (!drewTimerText && canRender(mc)
                && !(GomodFixes.isWeaveRuntime() && ConfigManager.isDeathmatchTimerUseGameBar())) {
            drawBossBar(mc, activeBossName, activeHealthScale);
        }
    }

    /** Keeps BossBar state clean on world unload, disconnect, or when overlay rendering is paused. */
    public static void clientTick(Minecraft mc) {
        awaitingBossText = false;
        restoreGameBar(); // Also recover if another mod cancelled the HUD before Post.
        updateBossStatus(mc, true);
    }

    /** Clears an owned boss bar immediately when the module is disabled or its threshold changes. */
    public static void onSettingChanged() {
        settingsDirty = true;
        updateBossStatus(Minecraft.getMinecraft(), true);
    }

    static void resetForTests(BossBarSink sink) {
        clearPollCache();
        TRACKER.reset();
        clearOwnedBossBar(sink);
    }

    private static long monotonicMs(long nanos) {
        return (nanos - MONOTONIC_ORIGIN_NANOS) / 1_000_000L;
    }

    private static long monotonicNowMs() {
        return monotonicMs(System.nanoTime());
    }

    private static void clearPollCache() {
        lastPolledWorld = null;
        lastPolledBoard = null;
        lastPolledRevision = Long.MIN_VALUE;
        lastPolledCountdown = null;
        settingsDirty = true;
    }

    private static void refreshForRender(Minecraft mc) {
        updateBossStatus(mc, false);
    }

    private static void updateBossStatus(Minecraft mc, boolean isTick) {
        if (mc == null || mc.theWorld == null || !ConfigManager.isDeathmatchTimerBossBarEnabled()) {
            clearPollCache();
            TRACKER.reset();
            clearOwnedBossBar(RENDER_SINK);
            return;
        }
        Scoreboard board = mc.theWorld.getScoreboard();
        boolean trackedBoard = board instanceof SidebarSnapshot.Access;
        long revision = trackedBoard ? SidebarSnapshot.revision(board) : Long.MIN_VALUE;
        boolean mustParse = settingsDirty
                || mc.theWorld != lastPolledWorld
                || board != lastPolledBoard
                || (trackedBoard ? revision != lastPolledRevision : isTick);
        long nowNanos = System.nanoTime();
        long nowMs = monotonicMs(nowNanos);
        long sidebarChangedMs = nowMs;
        if (mustParse) {
            lastPolledCountdown = GameContext.nextBlitzEvent(mc);
            lastPolledWorld = mc.theWorld;
            lastPolledBoard = board;
            lastPolledRevision = revision;
            settingsDirty = false;
            if (trackedBoard && revision > 0L) {
                long updatedNanos = SidebarSnapshot.lastUpdatedNanos(board);
                long ageNanos = nowNanos - updatedNanos;
                if (ageNanos >= 0L && ageNanos <= 2_000_000_000L) {
                    sidebarChangedMs = monotonicMs(updatedNanos);
                }
            }
        }
        if (!mustParse && lastPolledCountdown == null && !owningBossBar) {
            return;
        }
        BlitzCountdown next = lastPolledCountdown;
        int thresholdSeconds = next == null ? 0 : ConfigManager.getDeathmatchEventTiming(next.event);
        updateFromParsedSidebar(mc.theWorld, thresholdSeconds > 0, next, thresholdSeconds,
                nowMs, sidebarChangedMs, RENDER_SINK);
    }

    private static boolean canRender(Minecraft mc) {
        return activeVisible && activeBossName != null && mc != null && mc.theWorld != null
                && mc.thePlayer != null && mc.fontRendererObj != null
                && mc.gameSettings != null && !mc.gameSettings.hideGUI
                && !(mc.currentScreen instanceof GomodHudEditorGUI);
    }

    public static void renderHudEditorPreview(Minecraft mc) {
        int thresholdSeconds = ConfigManager.getDeathmatchTimerBossBarThresholdSeconds();
        long remainingMs = thresholdSeconds * 750L;
        drawBossBar(mc, formatBossBarText(BlitzEvent.STAR, remainingMs),
                computeHealthScale(remainingMs, thresholdSeconds));
    }

    public static Rectangle getHudBounds(ScaledResolution resolution) {
        int screenWidth = resolution.getScaledWidth();
        int screenCenterX = screenWidth / 2;
        int barHalfWidth = BOSS_BAR_WIDTH / 2;
        if (ConfigManager.isDeathmatchTimerUseGameBar()) {
            return new Rectangle(screenCenterX - barHalfWidth, GAME_BAR_Y, BOSS_BAR_WIDTH,
                    textY(GAME_BAR_Y, true) - GAME_BAR_Y + 9);
        }
        int horizontalTravel = Math.max(0, screenCenterX - barHalfWidth);
        int offsetX = Math.max(-horizontalTravel, Math.min(
                screenWidth < BOSS_BAR_WIDTH ? 0 : screenWidth - screenCenterX - barHalfWidth,
                ConfigManager.getDeathmatchTimerHudOffsetCenterX()));
        int height = BAR_OFFSET_Y + BOSS_BAR_HEIGHT;
        int top = Math.max(0, Math.min(resolution.getScaledHeight() - height, ConfigManager.getDeathmatchTimerHudPosY()));
        return new Rectangle(screenCenterX + offsetX - barHalfWidth, top, BOSS_BAR_WIDTH, height);
    }

    public static int textY(int barY, boolean gameBar) {
        return gameBar ? barY + BOSS_BAR_HEIGHT + GAME_BAR_TEXT_GAP : barY - BAR_OFFSET_Y;
    }

    static boolean drawExtraBar(boolean gameBar) {
        return !gameBar;
    }

    private static void drawBossBar(Minecraft mc, String bossName, float healthScale) {
        Rectangle bounds = getHudBounds(new ScaledResolution(mc));
        int centerX = bounds.x + bounds.width / 2;
        boolean gameBar = ConfigManager.isDeathmatchTimerUseGameBar();
        int barY = gameBar ? GAME_BAR_Y : bounds.y + BAR_OFFSET_Y;

        GlStateManager.pushMatrix();
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.enableAlpha();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        if (drawExtraBar(gameBar)) {
            mc.getTextureManager().bindTexture(Gui.icons);
            drawProgress(centerX, barY, healthScale);
        }
        int textX = centerX - mc.fontRendererObj.getStringWidth(bossName) / 2;
        mc.fontRendererObj.drawStringWithShadow(bossName, textX, textY(barY, gameBar), 0xFFFFFF);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.disableBlend();
        GlStateManager.popMatrix();
    }

    private static void drawProgress(float centerX, float y, float scale) {
        int x = Math.round(centerX - BOSS_BAR_WIDTH / 2.0F);
        int barY = Math.round(y);
        int fill = Math.max(0, Math.min(BOSS_BAR_WIDTH, (int) (scale * (BOSS_BAR_WIDTH + 1))));
        GlStateManager.color(1, 1, 1, 1);
        DRAW_HELPER.drawTexturedModalRect(x, barY, 0, 74, BOSS_BAR_WIDTH, BOSS_BAR_HEIGHT);
        if (fill > 0) DRAW_HELPER.drawTexturedModalRect(x, barY, 0, 79, fill, BOSS_BAR_HEIGHT);
    }

    /**
     * Evaluates a parsed sidebar countdown and updates the boss bar sink when active.
     * Package-private for deterministic unit tests without a live Minecraft world.
     */
    static boolean updateFromParsedSidebar(Object world, boolean enabled, BlitzCountdown next,
                                           int thresholdSeconds, long nowMs, BossBarSink sink) {
        return updateFromParsedSidebar(world, enabled, next, thresholdSeconds, nowMs, nowMs, sink);
    }

    static boolean updateFromParsedSidebar(Object world, boolean enabled, BlitzCountdown next,
                                           int thresholdSeconds, long nowMs, long sidebarChangedMs,
                                           BossBarSink sink) {
        if (!TRACKER.step(world, enabled, next, thresholdSeconds, nowMs, sidebarChangedMs, sink)) {
            clearOwnedBossBar(sink);
            return false;
        }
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

    public static String formatBossBarText(BlitzEvent event, long remainingMs) {
        long clampedMs = Math.max(0L, remainingMs);
        String timeText = formatCountdownDisplay(clampedMs);
        if (clampedMs <= URGENT_DECIMAL_THRESHOLD_MS) {
            return COLOR_RED + FORMAT_BOLD + event.label + ": "
                    + COLOR_WHITE + FORMAT_BOLD + timeText;
        }
        return COLOR_GOLD + event.label + ": " + COLOR_YELLOW + timeText;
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
        StringBuilder sb = new StringBuilder(6);
        sb.append(minutes).append(':');
        if (seconds < 10L) {
            sb.append('0');
        }
        sb.append(seconds);
        return sb.toString();
    }

    private static String formatTenthsSeconds(long remainingMs) {
        long tenths = Math.max(0L, (remainingMs + 99L) / 100L);
        StringBuilder sb = new StringBuilder(6);
        sb.append(tenths / 10L).append('.').append(tenths % 10L).append('s');
        return sb.toString();
    }

    static final class Tracker {
        private static final double DEFAULT_PERIOD_MS = 1000.0D;
        private static final double MIN_PERIOD_MS = 985.0D;
        private static final double MAX_PERIOD_MS = 1300.0D;
        private static final double PHASE_PLL_GAIN = 0.35D;
        private static final double PERIOD_BETA = 0.08D;
        private static final double MAX_PERIOD_ERROR_MS = 300.0D;
        private static final double MAX_SINGLE_TICK_PHASE_NUDGE_MS = 90.0D;
        private static final double PHASE_HARD_RESYNC_MS = 1200.0D;

        private Object lastWorld;
        private BlitzEvent lastEvent;
        private int durationSeconds;
        private long lastSidebarMs = -1L;
        private long lastChangeMs = 0L;
        private int stepCount = 0;
        private double estimatedPeriodMs = DEFAULT_PERIOD_MS;
        private double currentTickStartMs = 0.0D;
        private BlitzEvent cachedTextEvent;
        private long cachedTextKey = Long.MIN_VALUE;
        private String cachedText;

        void reset() {
            lastWorld = null;
            lastEvent = null;
            durationSeconds = 0;
            lastSidebarMs = -1L;
            lastChangeMs = 0L;
            stepCount = 0;
            estimatedPeriodMs = DEFAULT_PERIOD_MS;
            currentTickStartMs = 0.0D;
            cachedTextEvent = null;
            cachedTextKey = Long.MIN_VALUE;
            cachedText = null;
        }

        private void resetEvent(Object world, BlitzEvent event) {
            if (world != lastWorld) {
                estimatedPeriodMs = DEFAULT_PERIOD_MS;
            }
            lastWorld = world;
            lastEvent = event;
            durationSeconds = 0;
            lastSidebarMs = -1L;
            lastChangeMs = 0L;
            stepCount = 0;
            currentTickStartMs = 0.0D;
            cachedTextEvent = null;
            cachedTextKey = Long.MIN_VALUE;
            cachedText = null;
        }

        boolean step(Object world, boolean enabled, BlitzCountdown next, int thresholdSeconds,
                     long nowMs, long sidebarChangedMs, BossBarSink sink) {
            if (world == null || !enabled || next == null) {
                reset();
                return false;
            }
            long parsedSidebarMs = next.remainingMs;
            long effectiveChangeMs = Math.min(nowMs, sidebarChangedMs);
            if (world != lastWorld || next.event != lastEvent) {
                resetEvent(world, next.event);
            }
            durationSeconds = Math.max(durationSeconds, (int) (parsedSidebarMs / 1000L));
            if (parsedSidebarMs != lastSidebarMs) {
                long prevSidebarMs = lastSidebarMs;
                long prevChangeMs = lastChangeMs;
                long deltaSidebarMs = prevSidebarMs - parsedSidebarMs;
                long dtMs = effectiveChangeMs - prevChangeMs;
                boolean normalDecrease = prevSidebarMs >= 0L
                        && deltaSidebarMs >= 1000L && deltaSidebarMs <= 3000L
                        && (deltaSidebarMs % 1000L) == 0L
                        && dtMs > 0L;
                if (stepCount == 0 || !normalDecrease || dtMs > (deltaSidebarMs / 1000L) * 2000L) {
                    currentTickStartMs = effectiveChangeMs;
                    stepCount = 1;
                } else if (stepCount == 1) {
                    currentTickStartMs = effectiveChangeMs;
                    stepCount = 2;
                } else {
                    double deltaSec = deltaSidebarMs / 1000.0D;
                    double expectedStartMs = currentTickStartMs + deltaSec * estimatedPeriodMs;
                    double errorMs = effectiveChangeMs - expectedStartMs;
                    if (Math.abs(errorMs) > PHASE_HARD_RESYNC_MS) {
                        currentTickStartMs = effectiveChangeMs;
                    } else {
                        double nudge = Math.max(-MAX_SINGLE_TICK_PHASE_NUDGE_MS,
                                Math.min(MAX_SINGLE_TICK_PHASE_NUDGE_MS, errorMs * PHASE_PLL_GAIN));
                        currentTickStartMs = expectedStartMs + nudge;
                        double clampedError = Math.max(-MAX_PERIOD_ERROR_MS,
                                Math.min(MAX_PERIOD_ERROR_MS, errorMs));
                        estimatedPeriodMs = Math.max(MIN_PERIOD_MS,
                                Math.min(MAX_PERIOD_MS, estimatedPeriodMs + (clampedError / deltaSec) * PERIOD_BETA));
                    }
                    stepCount++;
                }
                lastSidebarMs = parsedSidebarMs;
                lastChangeMs = effectiveChangeMs;
            }
            int clampedThreshold = thresholdSeconds == ALWAYS ? durationSeconds
                    : Math.max(MIN_THRESHOLD_SECONDS, Math.min(MAX_THRESHOLD_SECONDS, thresholdSeconds));
            long thresholdMs = clampedThreshold * 1000L;
            if (parsedSidebarMs > thresholdMs) {
                return false;
            }
            long remainingMs;
            if (parsedSidebarMs <= 0L) {
                remainingMs = 0L;
            } else {
                double elapsedInSecondMs = (double) nowMs - currentTickStartMs;
                double predictedMs = (double) parsedSidebarMs - elapsedInSecondMs * (1000.0D / estimatedPeriodMs);
                long floorMs = Math.max(0L, parsedSidebarMs - SAME_SECOND_LAG_CLAMP_MS);
                long rounded = Math.round(predictedMs);
                remainingMs = Math.max(floorMs, Math.min(parsedSidebarMs, rounded));
            }
            float healthScale = computeHealthScale(remainingMs, clampedThreshold);
            long textKey = remainingMs > URGENT_DECIMAL_THRESHOLD_MS
                    ? Math.max(0L, (remainingMs + 999L) / 1000L)
                    : -1L - Math.max(0L, (remainingMs + 99L) / 100L);
            if (next.event != cachedTextEvent || textKey != cachedTextKey || cachedText == null) {
                cachedTextEvent = next.event;
                cachedTextKey = textKey;
                cachedText = formatBossBarText(next.event, remainingMs);
            }
            sink.apply(cachedText, healthScale, OWNED_STATUS_BAR_TIME, true);
            return true;
        }
    }
}
