package me.napim.gomod.features;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.util.EnumChatFormatting;
import net.weavemc.loader.api.event.MouseEvent;
import net.weavemc.loader.api.event.SubscribeEvent;
import net.weavemc.loader.api.event.TickEvent;
import me.napim.gomod.util.GuiOpener;
import org.lwjgl.input.Mouse;

import java.lang.reflect.Field;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Locale;

/**
 * Event-based fallback for adding the gomod button to the pause menu
 * when GuiIngameMenu mixins are skipped by Genesis.
 */
public class PauseMenuButtonFallback {
    private static final int GOMOD_BUTTON_ID = 999;

    private GuiButton gomodButton = null;
    private int lastScreenIdentity = 0;
    private Field buttonListField = null;
    private boolean buttonListFieldTried = false;
    private boolean lastLeftDown = false;
    private static long lastOpenMs = 0L;
    private static WeakReference<GuiScreen> lastOpenedPauseScreen = new WeakReference<GuiScreen>(null);
    private static GuiScreen activePauseMenuDrawScreen;
    private static boolean pauseMenuOverlayDrawn;

    @SubscribeEvent
    public void onTick(TickEvent event) {
        if (!ClientTickHub.isFeatureEnabled("PauseMenuButtonFallback")) return;
        long _profT = FeatureProfiler.begin("PauseMenuButtonFallback");
        try { refreshPauseMenuButton(); } finally { FeatureProfiler.end("PauseMenuButtonFallback", _profT); }
    }

    @SubscribeEvent
    public void onMouse(MouseEvent event) {
        if (event == null || !event.getButtonState() || event.getButton() != 0) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.currentScreen == null) {
            return;
        }

        GuiScreen screen = (GuiScreen) mc.currentScreen;
        List<GuiButton> buttons = getButtonList(screen);
        if (!isLikelyPauseMenuScreen(screen, buttons)) {
            return;
        }

        ensureButton(screen, mc, buttons);

        if (gomodButton == null) {
            return;
        }

        ScaledResolution sr = new ScaledResolution(mc);
        int mouseX = event.getX() * sr.getScaledWidth() / Math.max(1, mc.displayWidth);
        int mouseY = sr.getScaledHeight() - (event.getY() * sr.getScaledHeight() / Math.max(1, mc.displayHeight)) - 1;

        if (gomodButton.mousePressed(mc, mouseX, mouseY)) {
            try {
                gomodButton.playPressSound(mc.getSoundHandler());
            } catch (Throwable ignored) {
            }
            tryOpenGomodGui();
            event.setCancelled(true);
        }
    }

    private void refreshPauseMenuButton() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.currentScreen == null) {
            gomodButton = null;
            lastScreenIdentity = 0;
            lastLeftDown = false;
            return;
        }

        GuiScreen screen = (GuiScreen) mc.currentScreen;
        List<GuiButton> buttons = getButtonList(screen);
        if (!isLikelyPauseMenuScreen(screen, buttons)) {
            gomodButton = null;
            lastScreenIdentity = 0;
            lastLeftDown = false;
            return;
        }

        ensureButton(screen, mc, buttons);
        handleManualClick(mc);
    }

    private void ensureButton(GuiScreen screen, Minecraft mc, List<GuiButton> buttons) {
        if (screen == null) {
            return;
        }

        int identity = System.identityHashCode(screen);
        if (identity != lastScreenIdentity) {
            gomodButton = null;
            lastScreenIdentity = identity;
            buttonListField = null;
            buttonListFieldTried = false;
        }

        if (buttons == null) {
            buttons = getButtonList(screen);
        }
        GuiButton existingButton = findGomodButton(buttons);
        if (existingButton != null) {
            gomodButton = existingButton;
            positionGomodButton(gomodButton, buttons, screen.width, screen.height);
            return;
        }

        if (gomodButton == null) {
            gomodButton = createGomodButton(buttons, screen.width, screen.height);
        } else {
            positionGomodButton(gomodButton, buttons, screen.width, screen.height);
        }
        // Standard GuiIngameMenu renders buttonList itself. Custom client pause screens are rendered
        // through the GuiScreen mixin overlay so a client-specific draw method cannot hide this button.
        if (buttons != null && screen.getClass() == GuiIngameMenu.class) {
            buttons.add(gomodButton);
        }
    }

    public static GuiButton findGomodButton(List<GuiButton> buttons) {
        if (buttons == null) {
            return null;
        }
        for (GuiButton button : buttons) {
            if (button != null && (button.id == GOMOD_BUTTON_ID
                    || (button.displayString != null
                    && stripFormatting(button.displayString).toLowerCase(Locale.ROOT).contains("gomod")))) {
                return button;
            }
        }
        return null;
    }

    public static GuiButton createGomodButton(List<GuiButton> buttons, int screenWidth, int screenHeight) {
        int buttonWidth = Math.min(120, Math.max(70, screenWidth - 16));
        int buttonHeight = 20;
        int[] position = findButtonPosition(buttons, buttonWidth, buttonHeight, screenWidth, screenHeight);
        return new GuiButton(GOMOD_BUTTON_ID, position[0], position[1], buttonWidth, buttonHeight,
                EnumChatFormatting.DARK_GREEN + "gomod Menu");
    }

    public static void positionGomodButton(GuiButton button, List<GuiButton> buttons,
                                           int screenWidth, int screenHeight) {
        if (button == null) {
            return;
        }
        int buttonWidth = Math.min(120, Math.max(70, screenWidth - 16));
        int buttonHeight = 20;
        int[] position = findButtonPosition(buttons, buttonWidth, buttonHeight, screenWidth, screenHeight);
        button.width = buttonWidth;
        button.height = buttonHeight;
        button.xPosition = position[0];
        button.yPosition = position[1];
    }

    private static int[] findButtonPosition(List<GuiButton> buttons, int buttonWidth,
                                            int buttonHeight, int screenWidth, int screenHeight) {
        int x = (screenWidth - buttonWidth) / 2;
        if (buttons != null) {
            for (GuiButton button : buttons) {
                if (button == null || button.id == GOMOD_BUTTON_ID || button.displayString == null) {
                    continue;
                }
                String label = stripFormatting(button.displayString).toLowerCase(Locale.ROOT);
                if (isResumeLabel(label)) {
                    x = button.xPosition + (button.width - buttonWidth) / 2;
                    break;
                }
            }
        }
        x = Math.max(8, Math.min(Math.max(8, screenWidth - buttonWidth - 8), x));
        int y = findButtonY(buttons, buttonHeight, screenHeight);
        return new int[] { x, y };
    }

    private static int findButtonY(List<GuiButton> buttons, int buttonHeight, int screenHeight) {
        int fallbackY = screenHeight / 4 + 120 + 24;
        if (buttons == null || buttons.isEmpty()) {
            return clampButtonY(fallbackY, buttonHeight, screenHeight);
        }

        for (GuiButton button : buttons) {
            if (button == null || button.id == GOMOD_BUTTON_ID || button.displayString == null) {
                continue;
            }
            String label = stripFormatting(button.displayString).toLowerCase(Locale.ROOT);
            if (isExitLabel(label)) {
                int candidate = button.yPosition + button.height + 8;
                return clampButtonY(candidate, buttonHeight, screenHeight);
            }
        }

        for (GuiButton button : buttons) {
            if (button == null || button.id == GOMOD_BUTTON_ID || button.displayString == null) {
                continue;
            }
            String label = stripFormatting(button.displayString).toLowerCase(Locale.ROOT);
            if (isResumeLabel(label)) {
                int candidate = button.yPosition + button.height + 4;
                return clampButtonY(candidate, buttonHeight, screenHeight);
            }
        }

        int maxY = 0;
        for (GuiButton button : buttons) {
            if (button == null || button.id == GOMOD_BUTTON_ID) {
                continue;
            }
            maxY = Math.max(maxY, button.yPosition + button.height);
        }
        return clampButtonY(maxY + 4, buttonHeight, screenHeight);
    }

    private static int clampButtonY(int y, int buttonHeight, int screenHeight) {
        int minY = 8;
        int maxY = Math.max(minY, screenHeight - buttonHeight - 8);
        if (y < minY) {
            return minY;
        }
        if (y > maxY) {
            return maxY;
        }
        return y;
    }

    private void handleManualClick(Minecraft mc) {
        if (mc == null || gomodButton == null) {
            lastLeftDown = Mouse.isButtonDown(0);
            return;
        }

        boolean down = Mouse.isButtonDown(0);
        if (down && !lastLeftDown) {
            ScaledResolution sr = new ScaledResolution(mc);
            int mouseX = Mouse.getX() * sr.getScaledWidth() / Math.max(1, mc.displayWidth);
            int mouseY = sr.getScaledHeight() - (Mouse.getY() * sr.getScaledHeight() / Math.max(1, mc.displayHeight)) - 1;

            if (gomodButton.mousePressed(mc, mouseX, mouseY)) {
                try {
                    gomodButton.playPressSound(mc.getSoundHandler());
                } catch (Throwable ignored) {
                }
                tryOpenGomodGui();
            }
        }
        lastLeftDown = down;
    }

    public static void openGomodGuiFromPauseButton() {
        long now = System.currentTimeMillis();
        if (now - lastOpenMs < 250L) {
            return;
        }
        lastOpenMs = now;
        GuiOpener.open("me.napim.gomod.gui.GomodGUI");
    }

    /** Focus loss can request a pause while another screen is already open. */
    public static void markOpenedPauseScreen(GuiScreen previous, GuiScreen current) {
        if (current != previous && current != null && !(current instanceof GuiChat)) {
            lastOpenedPauseScreen = new WeakReference<GuiScreen>(current);
        }
    }

    /** Marks a draw cycle so the GuiIngameMenu hook can cover custom draw methods without double-rendering. */
    public static void beginPauseMenuDraw(GuiScreen screen) {
        activePauseMenuDrawScreen = screen;
        pauseMenuOverlayDrawn = false;
    }

    public static boolean wasPauseMenuOverlayDrawn(GuiScreen screen) {
        return activePauseMenuDrawScreen == screen && pauseMenuOverlayDrawn;
    }

    public static void markPauseMenuOverlayDrawn(GuiScreen screen) {
        if (activePauseMenuDrawScreen == screen) {
            pauseMenuOverlayDrawn = true;
        }
    }

    public static void endPauseMenuDraw(GuiScreen screen) {
        if (activePauseMenuDrawScreen == screen) {
            activePauseMenuDrawScreen = null;
            pauseMenuOverlayDrawn = false;
        }
    }

    private void tryOpenGomodGui() {
        openGomodGuiFromPauseButton();
    }

    @SuppressWarnings("unchecked")
    private List<GuiButton> getButtonList(GuiScreen screen) {
        try {
            Field field = getButtonListField(screen);
            if (field == null) {
                return null;
            }
            Object value = field.get(screen);
            if (value instanceof List) {
                return (List<GuiButton>) value;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Field getButtonListField(GuiScreen screen) {
        if (buttonListFieldTried) {
            return buttonListField;
        }
        buttonListFieldTried = true;
        Field field = tryGetButtonListField(GuiScreen.class);
        if (field != null) {
            buttonListField = field;
            return field;
        }
        if (screen != null) {
            for (Class<?> cls = screen.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
                field = tryGetButtonListField(cls);
                if (field != null) {
                    buttonListField = field;
                    return field;
                }
                field = tryFindButtonListField(screen, cls);
                if (field != null) {
                    buttonListField = field;
                    return field;
                }
            }
        }
        return null;
    }

    private Field tryFindButtonListField(GuiScreen screen, Class<?> cls) {
        for (Field candidate : cls.getDeclaredFields()) {
            if (!List.class.isAssignableFrom(candidate.getType())) {
                continue;
            }
            candidate.setAccessible(true);
            try {
                Object value = candidate.get(screen);
                if (!(value instanceof List)) {
                    continue;
                }
                List<?> list = (List<?>) value;
                if (list.isEmpty()) {
                    return candidate;
                }
                for (Object item : list) {
                    if (item instanceof GuiButton) {
                        return candidate;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private Field tryGetButtonListField(Class<?> cls) {
        if (cls == null) {
            return null;
        }
        String[] names = new String[] { "buttonList", "field_146292_n" };
        for (String name : names) {
            try {
                Field field = cls.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static boolean isLikelyPauseMenuScreen(GuiScreen screen, List<GuiButton> buttons) {
        if (screen == null || screen instanceof GuiChat) {
            return false;
        }
        if (lastOpenedPauseScreen.get() == screen) {
            return true;
        }
        if (screen instanceof GuiIngameMenu) {
            return true;
        }
        String className = screen.getClass().getName().toLowerCase(Locale.ROOT);
        if (className.contains("ingamemenu") || className.contains("pause")
                || className.contains("escmenu") || className.contains("gamepause")) {
            return true;
        }
        boolean hasResume = false;
        boolean hasOptionsOrExit = false;
        boolean hasExplicitReturnToGame = false;
        if (buttons != null) {
            for (GuiButton button : buttons) {
                if (button == null || button.displayString == null) {
                    continue;
                }
                String label = stripFormatting(button.displayString).toLowerCase(Locale.ROOT);
                if (label.contains("return to game") || label.contains("back to game")) {
                    hasExplicitReturnToGame = true;
                }
                if (isResumeLabel(label)) {
                    hasResume = true;
                }
                if (isExitLabel(label) || label.equals("options") || label.contains("options")) {
                    hasOptionsOrExit = true;
                }
                if (hasExplicitReturnToGame) {
                    return true;
                }
            }
        }
        return hasResume && hasOptionsOrExit;
    }

    private static boolean isResumeLabel(String label) {
        return label != null && (label.contains("return to game") || label.contains("back to game")
                || label.equals("resume") || label.contains("resume game")
                || label.equals("continue") || label.contains("continue game"));
    }

    private static boolean isExitLabel(String label) {
        return label != null && (label.contains("save and quit to title") || label.contains("disconnect")
                || label.contains("return to menu") || label.contains("return to title")
                || label.contains("quit to title") || label.contains("leave world"));
    }

    private static String stripFormatting(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String stripped = EnumChatFormatting.getTextWithoutFormattingCodes(text);
        return stripped == null ? "" : stripped;
    }
}
