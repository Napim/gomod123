package me.napim.gomod.features;

import org.junit.Test;
import static org.junit.Assert.*;

public class LocalHypixelNametagTest {
    @Test public void localLabelKeepsServerNickInsteadOfAccountName() {
        String nick = GomodPlayerNametagLabels.serverNick("AccountName", "ServerNick", null);
        assertEquals("\u00a7aServerNick\u00a7r", GomodPlayerNametagLabels.localLabel(
                "\u00a7aAccountName\u00a7r", "AccountName", nick));
    }

    @Test public void rawDisplayCanCarryNickWhenProfileStillUsesAccountName() {
        assertEquals("ServerNick", GomodPlayerNametagLabels.serverNick(
                "AccountName", "AccountName", "\u00a7b[MVP+] ServerNick [TAG]"));
        assertNull(GomodPlayerNametagLabels.serverNick("AccountName", "AccountName", "[VIP] AccountName"));
        assertNull(GomodPlayerNametagLabels.serverNick("AccountName", "AccountName", null));
    }

    @Test public void preservesNativeNickAndOtherRows() {
        for (String line : new String[]{"\u00a7d[VIP] ServerNick", "20 HP", "AccountName2"}) {
            assertEquals(line, GomodPlayerNametagLabels.localLabel(line, "AccountName", "ServerNick"));
        }
    }
}
