package me.napim.gomod.gui;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Pure-Java unit tests for {@link GuiHeader#normalizeFormattingForGetStringWidth(String)}.
 */
public final class GuiHeaderTest {

    @Test
    public void leavesNullEmptyPlainAndSingleStyleStringsUnchanged() {
        assertNull(GuiHeader.normalizeFormattingForGetStringWidth(null));
        assertEquals("", GuiHeader.normalizeFormattingForGetStringWidth(""));

        String plain = "Plain text";
        assertSame(plain, GuiHeader.normalizeFormattingForGetStringWidth(plain));

        String title = "\u00A7b\u00A7lChest Routes Settings";
        assertSame(title, GuiHeader.normalizeFormattingForGetStringWidth(title));

        String sub = "\u00A77Rendering and keybinds";
        assertSame(sub, GuiHeader.normalizeFormattingForGetStringWidth(sub));

        String trailing = "abc\u00A7";
        assertSame(trailing, GuiHeader.normalizeFormattingForGetStringWidth(trailing));
    }

    @Test
    public void insertsResetBeforeColorCodeAfterBoldUnlessAlreadyReset() {
        assertEquals("\u00A7b\u00A7lTitle \u00A7r\u00A77subtitle",
                GuiHeader.normalizeFormattingForGetStringWidth("\u00A7b\u00A7lTitle \u00A77subtitle"));

        String alreadyReset = "\u00A7b\u00A7lTitle \u00A7r\u00A77subtitle";
        assertSame(alreadyReset, GuiHeader.normalizeFormattingForGetStringWidth(alreadyReset));

        assertEquals("\u00A7b\u00A7l\u00A7oBoldItalic \u00A7r\u00A7aGreen",
                GuiHeader.normalizeFormattingForGetStringWidth("\u00A7b\u00A7l\u00A7oBoldItalic \u00A7aGreen"));

        assertEquals("\u00A7b\u00A7LBold \u00A7r\u00A7FWhite",
                GuiHeader.normalizeFormattingForGetStringWidth("\u00A7b\u00A7LBold \u00A7FWhite"));
    }
}
