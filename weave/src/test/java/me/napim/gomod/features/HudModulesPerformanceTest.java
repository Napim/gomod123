package me.napim.gomod.features;

import org.junit.Assert;
import org.junit.Test;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Unit tests verifying exact formatting, geometry, and string-matching parity
 * for the HUD module performance optimizations.
 */
public class HudModulesPerformanceTest {

    @Test
    public void playerTargetDistanceMatchesLegacyFormat() {
        double[] dists = {0.0, 0.04, 0.05, 0.99, 12.34, 99.96, 125.5};
        double[] verts = {-12.34, -2.01, -2.0, -0.5, -0.49, 0.0, 0.49, 0.5, 1.99, 2.0, 15.8};
        for (double dist : dists) {
            String legacyNoVert = String.format(Locale.US, "%.1fm", dist);
            Assert.assertEquals("dist=" + dist,
                    legacyNoVert,
                    PlayerTarget.formatTargetDistanceText(dist, 0.0, false));
            for (double dy : verts) {
                double abs = Math.abs(dy);
                String arrowColor = abs >= 2.0 ? (dy > 0 ? "\u00A7a" : "\u00A7c") : "\u00A7f";
                String arrow = abs < 0.5 ? "\u25CF" : (dy > 0 ? "\u25B2" : "\u25BC");
                String expected = String.format(Locale.US, "%.1fm (%s%s\u00A7r %.1f)", dist, arrowColor, arrow, abs);
                Assert.assertEquals("dist=" + dist + ", dy=" + dy,
                        expected,
                        PlayerTarget.formatTargetDistanceText(dist, dy, true));
            }
        }
    }

    @Test
    public void playerTargetTeamAndPlayerNameValidationMatchesRegex() {
        String[] teamNames = {
                null, "", "Red", "Blue", "a908203421f7", "0123456789a", "0123456789",
                "g123456789ab", "TeamAlpha_1", "TooLongTeamNameOver20Ch"
        };
        for (String team : teamNames) {
            boolean expected = legacyIsValidTeamName(team);
            Assert.assertEquals("team=" + team, expected, PlayerTarget.isValidTeamName(team));
        }

        String[] playerNames = {
                null, "", "ab", "Steve", "Player_123", "9lv5qpr1j8", "9Lv5qpr1j8",
                "0123456789", "01234567890", "Invalid-Name", "TooLongPlayerName17"
        };
        for (String name : playerNames) {
            boolean expected = legacyIsRealPlayerName(name);
            Assert.assertEquals("player=" + name, expected, PlayerTarget.isRealPlayerName(name));
        }
    }

    private static boolean legacyIsValidTeamName(String teamName) {
        if (teamName == null || teamName.isEmpty()) return false;
        if (teamName.length() <= 3) return true;
        if (teamName.length() > 20) return false;
        if (teamName.length() > 10 && teamName.matches("^[0-9a-fA-F]+$")) return false;
        if (teamName.matches(".*[g-zG-Z].*")) return true;
        if (teamName.matches("^[0-9a-fA-F]+$")) return teamName.length() <= 10;
        return true;
    }

    private static boolean legacyIsRealPlayerName(String name) {
        if (name == null || name.length() < 3 || name.length() > 16) return false;
        if (!name.matches("^[a-zA-Z0-9_]+$")) return false;
        if (name.matches("^[0-9][a-z0-9]{9}$")) return false;
        return true;
    }

    @Test
    public void armorStatusPercentageMatchesDecimalFormat() {
        DecimalFormat legacyFmt = new DecimalFormat("#0.00", DecimalFormatSymbols.getInstance(Locale.US));
        int[][] cases = {
                {0, 100}, {1, 100}, {1, 3}, {2, 3}, {99, 100}, {100, 100},
                {1, 1561}, {780, 1561}, {1, 400}, {1, 800}, {3, 800}, {363, 363}
        };
        for (int[] c : cases) {
            int rem = c[0];
            int max = c[1];
            double pct = (double) rem / (double) max * 100.0;
            String expected = pct >= 100.0 ? "100%" : legacyFmt.format(pct) + "%";
            Assert.assertEquals(rem + "/" + max,
                    expected,
                    MoreHudArmorStatusFeature.formatDurabilityPercentage(rem, max));
        }
        Assert.assertEquals("", MoreHudArmorStatusFeature.formatDurabilityPercentage(10, 0));
    }

    @Test
    public void coordsRingTrigTableAndDiscScanlinesAreExact() {
        Assert.assertEquals(MoreHudCoordsFeature.COMPASS_RING_SEGMENTS + 1, MoreHudCoordsFeature.COMPASS_RING_COS.length);
        Assert.assertEquals(MoreHudCoordsFeature.COMPASS_RING_SEGMENTS + 1, MoreHudCoordsFeature.COMPASS_RING_SIN.length);
        Assert.assertEquals(1.0f, MoreHudCoordsFeature.COMPASS_RING_COS[0], 1e-6f);
        Assert.assertEquals(0.0f, MoreHudCoordsFeature.COMPASS_RING_SIN[0], 1e-6f);
        Assert.assertEquals(0.0f, MoreHudCoordsFeature.COMPASS_RING_COS[24], 1e-6f);
        Assert.assertEquals(1.0f, MoreHudCoordsFeature.COMPASS_RING_SIN[24], 1e-6f);

        for (int r = 1; r <= 4; r++) {
            Set<Long> expectedPixels = new HashSet<Long>();
            int r2 = r * r;
            for (int dy = -r; dy <= r; dy++) {
                for (int dx = -r; dx <= r; dx++) {
                    if (dx * dx + dy * dy <= r2) {
                        expectedPixels.add((((long) dx) << 32) ^ (dy & 0xFFFFFFFFL));
                    }
                }
            }
            Set<Long> scanlinePixels = new HashSet<Long>();
            for (int dy = -r; dy <= r; dy++) {
                int span = MoreHudCoordsFeature.discRowSpan(r, dy);
                Assert.assertTrue("radius=" + r + " dy=" + dy, span >= 0);
                for (int dx = -span; dx <= span; dx++) {
                    scanlinePixels.add((((long) dx) << 32) ^ (dy & 0xFFFFFFFFL));
                }
            }
            Assert.assertEquals("radius=" + r, expectedPixels, scanlinePixels);
        }
    }

    @Test
    public void mountDistanceMatchesLegacyFormat() {
        double[] values = {-1.0, 0.0, 0.04, 0.05, 5.55, 17.4, 128.99};
        for (double v : values) {
            String expected = String.format(Locale.US, "%.1f", Math.max(0.0, v));
            Assert.assertEquals("v=" + v, expected, HorseDonkeyTracker.formatMountDistance(v));
        }
    }

    @Test
    public void mobEffectDurationMatchesLegacyFormat() {
        int[] ticks = {-5, 0, 1, 19, 20, 180, 1200, 1234, 32147, 32148, 32767};
        for (int t : ticks) {
            String expected;
            if (t > 32147) {
                expected = "**:**";
            } else {
                int clamped = Math.max(0, t);
                int totalSeconds = (clamped + 19) / 20;
                expected = String.format(Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60);
            }
            Assert.assertEquals("ticks=" + t, expected, MobHealthDisplay.formatMobEffectDuration(t));
        }
    }

    @Test
    public void moreHudAndKitTimerFormattersMatchLegacyFormat() {
        long[] millisCases = {0L, 1L, 999L, 1000L, 9949L, 9950L, 10000L, 45000L, 60000L, 125000L};
        for (long ms : millisCases) {
            long totalSec = Math.max(0L, (ms + 999L) / 1000L);
            String expectedMmSs = String.format(Locale.ROOT, "%d:%02d", totalSec / 60L, totalSec % 60L);
            Assert.assertEquals("mmss ms=" + ms, expectedMmSs, BlitzKitTimerHUD.formatMmSs(ms));

            double secs = Math.round(Math.max(0.0, ms / 1000.0) * 10.0) / 10.0;
            String expectedTenths = String.format(Locale.ROOT, "%.1f", secs);
            Assert.assertEquals("tenths ms=" + ms, expectedTenths, BlitzKitTimerHUD.formatTenthsSeconds(ms));
        }

        double[] timerSecs = {0.0, 0.04, 0.05, 5.24, 19.99, 20.0};
        for (double s : timerSecs) {
            Assert.assertEquals("timer s=" + s,
                    String.format(Locale.US, "%.1f", s),
                    MoreHudFeature.formatDecimalEffectTimerPlain(s));
        }
    }
}
