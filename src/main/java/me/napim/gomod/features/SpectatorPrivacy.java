package me.napim.gomod.features;

import com.mojang.authlib.GameProfile;
import me.napim.gomod.mixins.NetworkPlayerInfoAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.util.IChatComponent;
import java.lang.ref.WeakReference;

/** Inspect server identity before either relay publishes a role, including chat between ticks. */
final class SpectatorPrivacy {
    private static final SpectatorPrivacy CURRENT = new SpectatorPrivacy();
    private WeakReference<Object> world = new WeakReference<>(null);
    private boolean nickSeen;

    static boolean blocks(Minecraft mc, boolean spectator) {
        if (CURRENT.world.get() != mc.theWorld || !CURRENT.nickSeen) {
            NetworkPlayerInfo row = mc.getNetHandler() == null ? null
                    : mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
            GameProfile source = RemoteDisguiseManager.getSourceProfile(row);
            IChatComponent display = row instanceof NetworkPlayerInfoAccessor
                    ? ((NetworkPlayerInfoAccessor) row).gomod$getDisplayName() : null;
            String account = mc.getSession() == null ? null : mc.getSession().getUsername();
            String profile = source == null ? null : source.getName();
            return CURRENT.observe(mc.theWorld, account, profile, display == null ? null : display.getFormattedText(),
                    spectator, ConfigManager.isSpectatorNickPrivacyEnabled());
        }
        return spectator && ConfigManager.isSpectatorNickPrivacyEnabled();
    }

    boolean observe(Object current, String account, String profile, String display, boolean spectator, boolean enabled) {
        // Keep evidence from the alive TAB row even if Hypixel replaces it after death.
        if (world.get() != current) {
            world = new WeakReference<>(current);
            nickSeen = false;
        }
        if (account == null || account.isEmpty() || profile == null || profile.isEmpty()) {
            return spectator && enabled;
        }
        nickSeen |= GomodPlayerNametagLabels.serverNick(account, profile, display) != null;
        return spectator && enabled && nickSeen;
    }
}
