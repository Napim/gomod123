package me.napim.gomod.gui;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.GlStateManager;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Green selection overlay + border animation (Map Queuer style) for Enabled module toggles.
 */
public final class GomodEnabledButtonOverlay {

    public static final long ANIMATION_DURATION_MS = 800L;

    private final Map<String, Long> animationStart = new ConcurrentHashMap<String, Long>();

    public void startAnimation(String key) {
        if (key != null) {
            animationStart.put(key, System.currentTimeMillis());
        }
    }

    public void clearAnimation(String key) {
        if (key != null) {
            animationStart.remove(key);
        }
    }

    /** Draw overlay on {@code button} when {@code enabled} is true (call after {@code super.drawScreen}). */
    public void draw(String key, GuiButton button, boolean enabled) {
        draw(key, button, enabled, 1.0F);
    }

    /** Draw overlay with caller-provided opacity so scroll-faded buttons and overlays stay in sync. */
    public void draw(String key, GuiButton button, boolean enabled, float alpha) {
        if (button == null || !button.visible || !enabled) {
            return;
        }
        alpha = Math.max(0.0F, Math.min(1.0F, alpha));
        if (alpha <= 0.01F) {
            return;
        }
        int x = button.xPosition;
        int y = button.yPosition;
        int w = button.width;
        int h = button.height;
        if (animationStart.containsKey(key)) {
            drawAnimated(x, y, w, h, key, alpha);
        } else {
            drawStatic(x, y, w, h, alpha);
        }
    }

    public static void drawStatic(int x, int y, int width, int height) {
        drawStatic(x, y, width, height, 1.0F);
    }

    public static void drawStatic(int x, int y, int width, int height, float alpha) {
        GlStateManager.pushMatrix();
        try {
            GlStateManager.disableDepth();
            GlStateManager.translate(0, 0, 300);
            GlStateManager.enableBlend();
            Gui.drawRect(x, y, x + width, y + height, withAlpha(0x204CAF50, alpha));
            drawBorder(x, y, width, height, withAlpha(0xFF4CAF50, alpha), 1.0F, 1.0F);
        } finally {
            GlStateManager.enableDepth();
            GlStateManager.popMatrix();
        }
    }

    public void drawAnimated(int x, int y, int width, int height, String key) {
        drawAnimated(x, y, width, height, key, 1.0F);
    }

    public void drawAnimated(int x, int y, int width, int height, String key, float alpha) {
        Long startTime = animationStart.get(key);
        if (startTime == null) {
            drawStatic(x, y, width, height, alpha);
            return;
        }

        GlStateManager.pushMatrix();
        try {
            GlStateManager.disableDepth();
            GlStateManager.translate(0, 0, 300);
            GlStateManager.enableBlend();

            int fill = withAlpha(0x204CAF50, alpha);
            int border = withAlpha(0xFF4CAF50, alpha);
            Gui.drawRect(x, y, x + width, y + height, fill);

            long elapsed = System.currentTimeMillis() - startTime;
            float progress = Math.min(1.0F, Math.max(0.0F, (float) elapsed / ANIMATION_DURATION_MS));
            float sideProgress = Math.min(1.0F, progress * 2.0F);
            float capProgress = Math.max(0.0F, (progress - 0.5F) * 2.0F);
            drawBorder(x, y, width, height, border, sideProgress, capProgress);

            if (progress >= 1.0f) {
                animationStart.remove(key);
            }
        } finally {
            GlStateManager.enableDepth();
            GlStateManager.popMatrix();
        }
    }

    private static void drawBorder(int x, int y, int width, int height, int color, float sideProgress,
            float capProgress) {
        int right = x + width;
        int bottom = y + height;
        int sideWidth = Math.min(2, width / 2);
        int capHeight = Math.min(2, height / 2);
        int centerY = y + height / 2;
        int sideTop = centerY - (int) ((centerY - y) * sideProgress);
        int sideBottom = centerY + (int) ((bottom - centerY) * sideProgress);
        Gui.drawRect(x, sideTop, x + sideWidth, sideBottom, color);
        Gui.drawRect(right - sideWidth, sideTop, right, sideBottom, color);

        // The side strips own the corners so each border pixel is blended once.
        if (capProgress <= 0.0F) {
            return;
        }
        int capLeft = x + sideWidth;
        int capRight = right - sideWidth;
        if (capProgress >= 1.0F) {
            Gui.drawRect(capLeft, y, capRight, y + capHeight, color);
            Gui.drawRect(capLeft, bottom - capHeight, capRight, bottom, color);
            return;
        }
        int centerX = capLeft + (capRight - capLeft) / 2;
        int leftEnd = capLeft + (int) ((centerX - capLeft) * capProgress);
        int rightStart = capRight - (int) ((capRight - centerX) * capProgress);
        Gui.drawRect(capLeft, y, leftEnd, y + capHeight, color);
        Gui.drawRect(rightStart, y, capRight, y + capHeight, color);
        Gui.drawRect(capLeft, bottom - capHeight, leftEnd, bottom, color);
        Gui.drawRect(rightStart, bottom - capHeight, capRight, bottom, color);
    }

    private static int withAlpha(int argb, float alphaMultiplier) {
        int alpha = (argb >>> 24) & 0xFF;
        int scaledAlpha = Math.max(0, Math.min(255, Math.round(alpha * alphaMultiplier)));
        return (scaledAlpha << 24) | (argb & 0x00FFFFFF);
    }
}
