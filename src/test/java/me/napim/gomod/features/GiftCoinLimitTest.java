package me.napim.gomod.features;

import java.time.Instant;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class GiftCoinLimitTest {
    private final GiftCoinLimit limit = new GiftCoinLimit();
    private final UUID account = UUID.randomUUID();
    private final long now = Instant.parse("2026-12-13T04:59:50Z").toEpochMilli();
    private final String xp = "+5 Hypixel Experience (Seasonal Event)";
    private final String coins = "+5 coins! (Triple Coins + EXP, Patat's Network Booster) (Seasonal Event)";

    @Test public void ignoresCoinBoostersOtherPlayersAndLateXp() {
        limit.observe(account, "Alex", "You found a COMMON Gift!", now);
        limit.observe(account, "Alex", coins, now);
        assertFalse(limit.observe(account, "Alex", xp, now));
        limit.observe(account, "Alex", "Sam found an EPIC Gift in a chest!", now);
        assertFalse(limit.observe(account, "Alex", xp, now));
        limit.observe(account, "Alex", "You found a RARE Gift!", now);
        assertFalse(limit.observe(account, "Alex", xp, now + 3000));
        assertFalse(limit.reached(account, now + 3000));
    }

    @Test public void survivesRestartForSameAccountUntilEasternMidnight() {
        limit.observe(account, "Alex", "Alex found a LEGENDARY Gift in a chest!", now);
        assertTrue(limit.observe(account, "Alex", xp, now + 100));
        GiftCoinLimit restored = new GiftCoinLimit();
        restored.restore(limit.snapshot(now + 200), now + 300);
        assertFalse(restored.reached(UUID.randomUUID(), now + 400));
        assertTrue(restored.reached(account, now + 9999));
        assertFalse(restored.reached(account, now + 10000));
        assertEquals(Instant.parse("2026-07-14T04:00:00Z").toEpochMilli(),
                GiftCoinLimit.nextReset(Instant.parse("2026-07-13T12:00:00Z").toEpochMilli()));
    }

    @Test public void coinPayoutRestoresVisibilityAndLateRewardCannotCrossReset() {
        limit.observe(account, "Alex", "You found a RARE Gift!", now);
        assertTrue(limit.observe(account, "Alex", "+15 Hypixel XP!", now));
        assertTrue(limit.observe(account, "Alex", coins, now + 500));
        assertFalse(limit.reached(account, now + 500));
        limit.observe(account, "Alex", "You found a RARE Gift!", now + 9900);
        assertFalse(limit.observe(account, "Alex", xp, now + 10100));
    }
}
