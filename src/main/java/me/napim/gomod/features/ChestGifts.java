package me.napim.gomod.features;

import java.util.UUID;
import java.util.Locale;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import me.napim.gomod.util.MinecraftAccountUuid;
import me.napim.gomod.util.GameContext;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

public final class ChestGifts {
    public enum Rarity {
        // SkullOwner texture IDs from the December chest capture.
        COMMON(1, "\u00a7a", "14dfd36e786d2dd9dde62a3665df1384e2d021942f77e3f3227c80372f7412"),
        RARE(2, "\u00a7b", "c2ba3ae66ab82ceca55d5578a35c28115427c28eba7e05d42ad8bab21acf9"),
        EPIC(4, "\u00a75", "6d11c1292762fbbd9911ec2371531e01664269daec2afdef8e4f6b05be223f6"),
        LEGENDARY(8, "\u00a76", "9cd02c5d81a23a27dfec488a6bb06639b14036f7a4dfcc9a5a3f8087a23aa5");

        public final int bit;
        public final String color;
        private final String texture;

        Rarity(int bit, String color, String texture) {
            this.bit = bit;
            this.color = color;
            this.texture = texture;
        }
    }

    private static final String GIFT = "(COMMON|RARE|EPIC|LEGENDARY) Gift";
    private static final Pattern ANNOUNCEMENT = Pattern.compile(
            "(?:[A-Za-z0-9_]{1,16} found an? " + GIFT + " in a chest!|You found an? " + GIFT + "!)");
    private static final Pattern ITEM = Pattern.compile(GIFT, Pattern.CASE_INSENSITIVE);
    static final GiftCoinLimit LIMIT = new GiftCoinLimit();

    private ChestGifts() {}

    public static ItemStack previewHead(Rarity rarity) {
        String hash = rarity == Rarity.LEGENDARY ? ConfigManager.getLegendaryGiftTexture() : rarity.texture;
        if (hash == null || !hash.matches("[a-f0-9]{56,64}")) hash = rarity.texture;
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + hash + "\"}}}";
        NBTTagCompound texture = new NBTTagCompound();
        texture.setString("Value", Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)));
        NBTTagList textures = new NBTTagList();
        textures.appendTag(texture);
        NBTTagCompound properties = new NBTTagCompound();
        properties.setTag("textures", textures);
        NBTTagCompound owner = new NBTTagCompound();
        owner.setString("Id", UUID.nameUUIDFromBytes(hash.getBytes(StandardCharsets.UTF_8)).toString());
        owner.setTag("Properties", properties);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("SkullOwner", owner);
        NBTTagCompound display = new NBTTagCompound();
        display.setString("Name", rarity.color + "\u00a7l" + rarity.name() + " Gift");
        NBTTagList lore = new NBTTagList();
        lore.appendTag(new NBTTagString("\u00a77Click to claim!"));
        display.setTag("Lore", lore);
        tag.setTag("display", display);
        ItemStack head = new ItemStack(Items.skull, 1, 3);
        head.setTagCompound(tag);
        return head;
    }

    private static void rememberLegendaryHead(ItemStack stack) {
        String value = stack.getTagCompound().getCompoundTag("SkullOwner").getCompoundTag("Properties")
                .getTagList("textures", 10).getCompoundTagAt(0).getString("Value");
        if (value.isEmpty() || value.length() > 8192) return;
        try {
            String json = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
            Matcher match = Pattern.compile("textures\\.minecraft\\.net/texture/([a-f0-9]{56,64})\"").matcher(json);
            if (match.find()) ConfigManager.setLegendaryGiftTexture(match.group(1));
        } catch (IllegalArgumentException ignored) {
            // A malformed skull should never interrupt chest rendering.
        }
    }

    // Observe before chat cancellation, even when the user has hidden gift announcements.
    public static void observeReward(String text) {
        if (text == null || (!text.contains("Gift") && !text.contains("Seasonal Event")
                && !text.contains("Hypixel"))) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!GameContext.isOnHypixel(mc) || mc.getSession() == null) return;
        UUID account = MinecraftAccountUuid.current();
        if (account == null) return;
        String line = EnumChatFormatting.getTextWithoutFormattingCodes(text).trim();
        if (LIMIT.observe(account, mc.getSession().getUsername(), line, System.currentTimeMillis())) {
            ConfigManager.saveConfig();
        }
    }

    public static boolean isAnnouncement(String text) {
        return announcementRarity(text) != null;
    }

    public static boolean shouldHideMessage(String text) {
        if (!ConfigManager.isHideGiftMessagesEnabled()) return false;
        Rarity rarity = announcementRarity(text);
        return rarity != null && ConfigManager.isGiftSelected(true, rarity);
    }

    static Rarity announcementRarity(String text) {
        if (text == null || !text.contains("Gift")) return null;
        Matcher match = ANNOUNCEMENT.matcher(EnumChatFormatting.getTextWithoutFormattingCodes(text).trim());
        if (!match.matches()) return null;
        return Rarity.valueOf(match.group(1) != null ? match.group(1) : match.group(2));
    }

    static boolean isGiftName(String name) {
        return itemRarity(name) != null;
    }

    static Rarity itemRarity(String name) {
        if (name == null) return null;
        Matcher match = ITEM.matcher(EnumChatFormatting.getTextWithoutFormattingCodes(name).trim());
        return match.matches() ? Rarity.valueOf(match.group(1).toUpperCase(Locale.ROOT)) : null;
    }

    // Only filter chest GUI slots. Leave the backing inventory and player stacks intact.
    public static boolean shouldHide(Container container, Slot slot) {
        if (!(container instanceof ContainerChest) || slot == null
                || slot.inventory != ((ContainerChest) container).getLowerChestInventory()
                || (!ConfigManager.isHideChestGiftsEnabled() && !ConfigManager.getLegendaryGiftTexture().isEmpty())) return false;
        ItemStack stack = slot.getStack();
        // Hypixel uses player heads (skull variant 3) for the claimable gifts.
        if (stack == null || stack.getItem() != Items.skull || stack.getMetadata() != 3
                || !stack.hasDisplayName()) return false;
        Rarity rarity = itemRarity(stack.getDisplayName());
        if (rarity == null || !GameContext.isOnHypixel(Minecraft.getMinecraft())) return false;
        if (rarity == Rarity.LEGENDARY && ConfigManager.getLegendaryGiftTexture().isEmpty()) {
            rememberLegendaryHead(stack);
        }
        return ConfigManager.isHideChestGiftsEnabled() && ConfigManager.isGiftSelected(false, rarity)
                && (ConfigManager.isHideChestGiftsBeforeLimit()
                    || LIMIT.reached(MinecraftAccountUuid.current(), System.currentTimeMillis()));
    }
}
