package me.napim.gomod.features;

import me.napim.gomod.util.GameContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.weavemc.loader.api.event.PacketEvent;
import net.weavemc.loader.api.event.SubscribeEvent;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Accepts incoming Hypixel Blitz Teams requests according to the configured sender filter. */
public final class AutoTeamInvite {
    private static final String USERNAME = "[A-Za-z0-9_]{1,16}";
    private static final Pattern PLAYER_NAME = Pattern.compile(USERNAME);
    private static final String ACCEPT_COMMAND = "/team accept ";
    private static final Pattern ACCEPT_PROMPT = Pattern.compile(
            "\\[CLICK HERE\\] to accept or use " + ACCEPT_COMMAND + "(" + USERNAME + ")");
    private static final long DUPLICATE_WINDOW_NANOS = TimeUnit.SECONDS.toNanos(2);

    // Accessed on the client thread. A weak reference lets old worlds unload between invites.
    private final Map<String, Long> recentInvites = new HashMap<>();
    private WeakReference<WorldClient> lastWorld = new WeakReference<>(null);

    @SubscribeEvent
    public void onPacketReceived(PacketEvent.Receive event) {
        if (!(event.getPacket() instanceof S02PacketChat) || event.isCancelled()
                || !ConfigManager.isAutoTeamInviteEnabled()) {
            return;
        }
        S02PacketChat chat = (S02PacketChat) event.getPacket();
        if (chat.getType() != 0 && chat.getType() != 1) {
            return;
        }
        // The accept line contains the command's actual target, even when the announcement shows a different name.
        IChatComponent message = chat.getChatComponent();
        String inviter = message == null ? null : inviterFromPrompt(message.getUnformattedText());
        if (inviter == null || !ConfigManager.shouldAutoAcceptTeamInvite(inviter)) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        WorldClient world = mc.theWorld;
        EntityPlayerSP player = mc.thePlayer;
        NetHandlerPlayClient connection = mc.getNetHandler();
        if (world == null || player == null || connection == null) {
            return;
        }
        mc.addScheduledTask(() -> {
            if (mc.theWorld != world || mc.thePlayer != player || mc.getNetHandler() != connection
                    || !connection.getNetworkManager().isChannelOpen()
                    || !ConfigManager.shouldAutoAcceptTeamInvite(inviter) || inviter.equalsIgnoreCase(player.getName())
                    || !GameContext.isBlitzPregameLobby(mc) || GameContext.isBlitzHypixelHubQueueSidebar(mc)
                    || ReplaySettings.isReplayActive()) {
                return;
            }
            if (lastWorld.get() != world) {
                lastWorld = new WeakReference<>(world);
                recentInvites.clear();
            }
            long now = System.nanoTime();
            recentInvites.values().removeIf(received -> now - received >= DUPLICATE_WINDOW_NANOS);
            if (recentInvites.putIfAbsent(inviter.toLowerCase(Locale.ROOT), now) == null) {
                player.sendChatMessage(ACCEPT_COMMAND + inviter);
            }
        });
    }

    static boolean isValidPlayerName(String name) {
        return name != null && PLAYER_NAME.matcher(name).matches();
    }

    static String inviterFromPrompt(String text) {
        String plain = EnumChatFormatting.getTextWithoutFormattingCodes(text);
        if (plain == null) {
            return null;
        }
        Matcher prompt = ACCEPT_PROMPT.matcher(plain.trim());
        return prompt.matches() ? prompt.group(1) : null;
    }
}
