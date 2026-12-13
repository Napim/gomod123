package me.napim.gomod.features;

import com.google.gson.JsonParser;
import me.napim.gomod.features.SpectatorHotbar.Control;
import me.napim.gomod.features.SpectatorHotbar.Layout;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class SpectatorHotbarLayoutTest {
    @Test
    public void reservedPreviewsShowRealIconsBeforeJoiningAMatch() {
        Bootstrap.register();
        ItemStack[] preview = SpectatorHotbar.copyReservedPreview(null);
        for (int slot : new int[]{1, 5, 8, 9}) {
            assertNotNull("Missing Hypixel preview for slot " + slot, preview[slot - 1]);
        }
        assertSame(Items.compass, preview[0].getItem());
        assertSame(Items.comparator, preview[4].getItem());
        assertSame(Items.paper, preview[7].getItem());
        assertSame(Items.bed, preview[8].getItem());
        assertNull(preview[1]);
    }

    @Test
    public void oldConfigsHaveTheThreeControlsAndFreeRelaySlots() {
        Layout layout = Layout.read(null);
        assertSame(Control.NAMETAGS, layout.itemAt(2));
        assertSame(Control.KILLER_NAMETAG, layout.itemAt(3));
        assertSame(Control.SETTINGS, layout.itemAt(4));
        assertNull(layout.itemAt(6));
        assertNull(layout.itemAt(7));
    }

    @Test
    public void swappingAndDisablingSurviveSaveAndReload() {
        Layout edited = Layout.read(null).move(Control.SETTINGS, 2).move(Control.NAMETAGS, 7)
                .toggle(Control.KILLER_NAMETAG);
        Layout reloaded = Layout.read(new JsonParser().parse(edited.toJson().toString()));
        assertSame(Control.SETTINGS, reloaded.itemAt(2));
        assertSame(Control.NAMETAGS, reloaded.itemAt(7));
        assertNull(reloaded.itemAt(4));
        assertFalse(reloaded.isEnabled(Control.KILLER_NAMETAG));
        for (int reserved : new int[]{1, 5, 8, 9}) {
            assertSame(reloaded, reloaded.move(Control.SETTINGS, reserved));
        }
    }

    @Test
    public void conflictingOrInvalidSavedSlotsKeepWorkingControls() {
        Layout reloaded = Layout.read(new JsonParser().parse("{"
                + "\"nametags\":{\"slot\":5},"
                + "\"killerNametag\":{\"slot\":6,\"enabled\":false},"
                + "\"settings\":{\"slot\":6}}"));
        assertSame(Control.NAMETAGS, reloaded.itemAt(2));
        assertSame(Control.KILLER_NAMETAG, reloaded.itemAt(6));
        assertSame(Control.SETTINGS, reloaded.itemAt(4));
        assertNull(reloaded.itemAt(5));
        assertFalse(reloaded.isEnabled(Control.KILLER_NAMETAG));
        assertEquals(6, reloaded.slotOf(Control.KILLER_NAMETAG));
    }
}
