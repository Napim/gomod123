package me.napim.gomod.features;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import me.napim.gomod.gui.VisibleSpectatorsGUI;
import me.napim.gomod.util.ClientInputHelper;
import me.napim.gomod.util.GameContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/** Virtual controls. Never put a stack into the player's inventory or send it to Hypixel. */
public final class SpectatorHotbar {
    public enum Control {
        NAMETAGS("nametags", "Spectator nametags", 2),
        KILLER_NAMETAG("killerNametag", "Killer nametag", 3),
        SETTINGS("settings", "gomod Spectator Settings", 4);

        private final String configKey;
        public final String label;
        private final int defaultSlot;
        private ItemStack icon;

        Control(String configKey, String label, int defaultSlot) {
            this.configKey = configKey;
            this.label = label;
            this.defaultSlot = defaultSlot;
        }

        public ItemStack icon() {
            if (icon == null) {
                switch (this) {
                    case NAMETAGS: icon = new ItemStack(Items.name_tag); break;
                    case KILLER_NAMETAG: icon = new ItemStack(Items.skull); break;
                    case SETTINGS: icon = new ItemStack(Items.redstone); break;
                }
            }
            return icon;
        }
    }

    private static final Control[] CONTROLS = Control.values();
    private static final ItemStack[] reservedPreview = new ItemStack[9];
    private static EntityPlayer owner;
    private static boolean held;

    private SpectatorHotbar() {}

    /** One-based hotbar key, as shown by the layout editor. */
    public static boolean isReservedSlot(int slot) {
        return slot < 2 || slot > 7 || slot == 5;
    }

    static boolean available(int inventoryIndex, boolean occupied) {
        return !occupied && !isReservedSlot(inventoryIndex + 1);
    }

    /** Use server copies when available and the standard Blitz spectator items for the default preview. */
    public static ItemStack[] copyReservedPreview(Minecraft mc) {
        if (mc != null && !VisibleSpecs.isReplayContext() && VisibleSpecs.hasBlitzSpectatorHotbar(mc)) {
            for (int index = 0; index < reservedPreview.length; index++) {
                if (!isReservedSlot(index + 1)) continue;
                ItemStack stack = mc.thePlayer.inventory.getStackInSlot(index);
                if (stack != null) reservedPreview[index] = stack.copy();
            }
        }
        ItemStack[] preview = reservedPreview.clone();
        fillPreviewSlot(preview, 1, Items.compass, "\u00a7a\u00a7lTeleporter");
        fillPreviewSlot(preview, 5, Items.comparator, "\u00a7b\u00a7lSpectator Settings");
        fillPreviewSlot(preview, 8, Items.paper, "\u00a7b\u00a7lPlay Again");
        fillPreviewSlot(preview, 9, Items.bed, "\u00a7c\u00a7lReturn to Lobby");
        return preview;
    }

    private static void fillPreviewSlot(ItemStack[] preview, int slot, Item item, String name) {
        if (preview[slot - 1] == null) {
            preview[slot - 1] = new ItemStack(item).setStackDisplayName(name + "\u00a77 (Right Click)");
        }
    }

    /** Immutable layout so a swap updates both bindings in a single config change. */
    public static final class Layout {
        private final int[] slots;
        private final boolean[] enabled;

        private Layout(int[] slots, boolean[] enabled) {
            this.slots = slots;
            this.enabled = enabled;
        }

        static Layout read(JsonElement value) {
            int[] slots = new int[CONTROLS.length];
            boolean[] enabled = new boolean[CONTROLS.length];
            boolean[] used = new boolean[10];
            JsonObject settings = value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
            for (Control control : CONTROLS) {
                int index = control.ordinal();
                enabled[index] = true;
                JsonElement setting = settings.get(control.configKey);
                if (setting == null || !setting.isJsonObject()) continue;
                JsonObject item = setting.getAsJsonObject();
                int slot = readSlot(item.get("slot"));
                if (!isReservedSlot(slot) && !used[slot]) {
                    slots[index] = slot;
                    used[slot] = true;
                }
                JsonElement active = item.get("enabled");
                if (active != null && active.isJsonPrimitive() && active.getAsJsonPrimitive().isBoolean()) {
                    enabled[index] = active.getAsBoolean();
                }
            }
            // Keep valid saved bindings. Give missing or conflicting items a free slot.
            for (Control control : CONTROLS) {
                int index = control.ordinal();
                if (slots[index] != 0) continue;
                int slot = control.defaultSlot;
                if (used[slot]) {
                    for (int candidate = 2; candidate <= 7; candidate++) {
                        if (!isReservedSlot(candidate) && !used[candidate]) {
                            slot = candidate;
                            break;
                        }
                    }
                }
                slots[index] = slot;
                used[slot] = true;
            }
            return new Layout(slots, enabled);
        }

        private static int readSlot(JsonElement value) {
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return 0;
            try {
                return Integer.parseInt(value.getAsString());
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }

        JsonObject toJson() {
            JsonObject settings = new JsonObject();
            for (Control control : CONTROLS) {
                JsonObject item = new JsonObject();
                item.addProperty("slot", slotOf(control));
                item.addProperty("enabled", isEnabled(control));
                settings.add(control.configKey, item);
            }
            return settings;
        }

        public Control itemAt(int slot) {
            for (Control control : CONTROLS) {
                if (slotOf(control) == slot) return control;
            }
            return null;
        }

        public int slotOf(Control control) {
            return slots[control.ordinal()];
        }

        public boolean isEnabled(Control control) {
            return enabled[control.ordinal()];
        }

        Layout move(Control control, int slot) {
            int oldSlot = slotOf(control);
            if (oldSlot == slot || isReservedSlot(slot)) return this;
            int[] moved = slots.clone();
            Control displaced = itemAt(slot);
            if (displaced != null) moved[displaced.ordinal()] = oldSlot;
            moved[control.ordinal()] = slot;
            return new Layout(moved, enabled);
        }

        Layout toggle(Control control) {
            boolean[] changed = enabled.clone();
            changed[control.ordinal()] = !changed[control.ordinal()];
            return new Layout(slots, changed);
        }
    }

    public static void clientTick(Minecraft mc) {
        owner = null;
        if (mc == null || mc.thePlayer == null || mc.theWorld == null
                || !ConfigManager.isSpectatorHotbarEnabled() || VisibleSpecs.isReplayContext()
                || !VisibleSpecs.hasBlitzSpectatorHotbar(mc) || GameContext.isBlitzGameOverSidebar(mc)
                || GameContext.isBlitzMatchMapPregameSidebar(mc)) {
            held = false;
            return;
        }
        owner = mc.thePlayer;
        if (!ClientInputHelper.isUseItemHeldKeybindOnly(mc)) held = false;
    }

    private static Control visibleControl(EntityPlayer player, int inventoryIndex) {
        if (owner == null || owner != player || !ConfigManager.isSpectatorHotbarEnabled()
                || !available(inventoryIndex, player.inventory.getStackInSlot(inventoryIndex) != null)) return null;
        Layout layout = ConfigManager.getSpectatorHotbarLayout();
        Control control = layout.itemAt(inventoryIndex + 1);
        return control != null && layout.isEnabled(control) ? control : null;
    }

    public static void drawIcon(EntityPlayer player, int slot, int x, int y) {
        Control control = visibleControl(player, slot);
        if (control != null) Minecraft.getMinecraft().getRenderItem().renderItemIntoGUI(control.icon(), x, y);
    }

    public static ItemStack heldIcon(EntityLivingBase entity) {
        EntityPlayer player = owner;
        if (player == null || player != entity) return null;
        Control control = visibleControl(player, player.inventory.currentItem);
        return control == null ? null : control.icon();
    }

    private static String state(boolean enabled) {
        return enabled ? "\u00a7aON" : "\u00a7cOFF";
    }

    public static void drawLabel(ScaledResolution sr) {
        if (owner == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null) return;
        Control control = visibleControl(mc.thePlayer, owner.inventory.currentItem);
        if (control == null) return;
        String label = control.label;
        switch (control) {
            case NAMETAGS:
                String mode = VisibleSpecs.getNametagMode();
                label += ": " + (VisibleSpecs.NAMETAG_MODE_ONLY_IGN.equals(mode)
                        ? "\u00a7eOnly IGN" : state(VisibleSpecs.NAMETAG_MODE_ON.equals(mode)));
                break;
            case KILLER_NAMETAG:
                label += ": " + state(SpectatorKillerNametagOverlay.isEnabled());
                break;
            case SETTINGS:
                break;
        }
        label += " \u00a77(right click)";
        mc.fontRendererObj.drawStringWithShadow(label, (sr.getScaledWidth() - mc.fontRendererObj.getStringWidth(label)) / 2,
                sr.getScaledHeight() - 59, 0xFFFFFF);
    }

    public static boolean handleUseMouseButton(Minecraft mc, int button, boolean pressed) {
        if (mc == null || mc.gameSettings == null || button < 0
                || mc.gameSettings.keyBindUseItem.getKeyCode() != button - 100) return false;
        if (!pressed) {
            held = false;
            return false;
        }
        return tryHandleRightClick(mc);
    }

    public static boolean tryHandleRightClick(Minecraft mc) {
        if (owner == null || mc.currentScreen != null || mc.thePlayer != owner) return false;
        Control control = visibleControl(owner, owner.inventory.currentItem);
        if (control == null || !VisibleSpecs.hasBlitzSpectatorHotbar(mc)) return false;
        if (held) return true;
        held = true;
        switch (control) {
            case NAMETAGS: VisibleSpecs.cycleNametagMode(); break;
            case KILLER_NAMETAG: SpectatorKillerNametagOverlay.setEnabled(!SpectatorKillerNametagOverlay.isEnabled()); break;
            case SETTINGS: mc.displayGuiScreen(new VisibleSpectatorsGUI(null)); break;
        }
        return true;
    }
}
