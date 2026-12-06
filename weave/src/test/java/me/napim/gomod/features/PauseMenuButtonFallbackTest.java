package me.napim.gomod.features;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class PauseMenuButtonFallbackTest {
    private Field lastOpenedPauseScreen;
    private Object savedPauseScreen;

    @Before
    public void rememberPauseScreen() throws Exception {
        lastOpenedPauseScreen = PauseMenuButtonFallback.class.getDeclaredField("lastOpenedPauseScreen");
        lastOpenedPauseScreen.setAccessible(true);
        savedPauseScreen = lastOpenedPauseScreen.get(null);
    }

    @After
    public void restorePauseScreen() throws Exception {
        lastOpenedPauseScreen.set(null, savedPauseScreen);
    }

    @Test
    public void unchangedClientScreenDoesNotBecomeAPauseMenuOnFocusLoss() throws Exception {
        Object existingScreen = newScreen("GuiGameOver");
        markOpenedPauseScreen(existingScreen, existingScreen);

        assertFalse(isPauseScreen(existingScreen, Collections.emptyList()));
    }

    @Test
    public void chatIsIneligibleEvenIfItHasAPauseMenuButtonLabel() throws Exception {
        Object chat = newScreen("GuiChat");
        Object backToGame = Class.forName("net.minecraft.client.gui.GuiButton")
                .getConstructor(int.class, int.class, int.class, String.class)
                .newInstance(1, 0, 0, "Back to Game");
        markOpenedPauseScreen(null, chat);

        assertFalse(isPauseScreen(chat, Collections.emptyList()));
        assertFalse(isPauseScreen(chat, Collections.singletonList(backToGame)));
    }

    @Test
    public void preservesVanillaAndReplacementPauseMenus() throws Exception {
        Object replacement = newScreen("GuiGameOver");
        assertFalse(isPauseScreen(replacement, Collections.emptyList()));

        markOpenedPauseScreen(null, replacement);
        markOpenedPauseScreen(replacement, replacement);

        assertTrue(isPauseScreen(replacement, Collections.emptyList()));
        assertTrue(isPauseScreen(newScreen("GuiIngameMenu"), Collections.emptyList()));
    }

    private static Object newScreen(String simpleName) throws Exception {
        return Class.forName("net.minecraft.client.gui." + simpleName).getConstructor().newInstance();
    }

    private static void markOpenedPauseScreen(Object previous, Object current) throws Exception {
        Class<?> screenType = Class.forName("net.minecraft.client.gui.GuiScreen");
        PauseMenuButtonFallback.class.getMethod("markOpenedPauseScreen", screenType, screenType)
                .invoke(null, previous, current);
    }

    private static boolean isPauseScreen(Object screen, List<?> buttons) throws Exception {
        Class<?> screenType = Class.forName("net.minecraft.client.gui.GuiScreen");
        return (Boolean) PauseMenuButtonFallback.class.getMethod("isLikelyPauseMenuScreen", screenType, List.class)
                .invoke(null, screen, buttons);
    }
}
