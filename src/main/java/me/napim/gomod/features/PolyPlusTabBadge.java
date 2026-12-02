package me.napim.gomod.features;

import java.lang.reflect.Method;
import net.minecraft.client.network.NetworkPlayerInfo;

/** Reads the optional PolyPlus TAB badge layout without linking against the mod. */
final class PolyPlusTabBadge {
    private static final PolyPlusTabBadge COMPATIBILITY = findCompatibility();

    private final Method shouldBadgeTab;
    private final int advance;

    private PolyPlusTabBadge(Method shouldBadgeTab, int advance) {
        this.shouldBadgeTab = shouldBadgeTab;
        this.advance = advance;
    }

    static boolean isAvailable() {
        return COMPATIBILITY != null;
    }

    static int getAdvance(NetworkPlayerInfo row) {
        if (COMPATIBILITY == null) {
            return 0;
        }
        try {
            return Boolean.TRUE.equals(COMPATIBILITY.shouldBadgeTab.invoke(null, row)) ? COMPATIBILITY.advance : 0;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return 0;
        }
    }

    private static PolyPlusTabBadge findCompatibility() {
        try {
            Class<?> badge = Class.forName("org.polyfrost.polyplus.client.PolyPlusBadge", false,
                    NetworkPlayerInfo.class.getClassLoader());
            Method shouldBadgeTab = badge.getMethod("shouldBadgeTab", NetworkPlayerInfo.class);
            return new PolyPlusTabBadge(shouldBadgeTab, badge.getField("BADGE_ADVANCE").getInt(null));
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }
}
