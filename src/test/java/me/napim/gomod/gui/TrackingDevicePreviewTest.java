package me.napim.gomod.gui;

import org.junit.Test;
import static org.junit.Assert.*;

public class TrackingDevicePreviewTest {
    @Test public void stepsWithoutFrameJitterAndStaysInsideBar() {
        TrackingDevicePreview preview = new TrackingDevicePreview();
        int changes = 0;
        int previous = 0;
        for (long ms = 0; ms < 60000; ms += 100) {
            preview.update(ms);
            assertTrue(preview.size() >= 1 && preview.size() <= 3);
            int first = preview.offset(0);
            if (first != previous) changes++;
            previous = first;
            for (int i = 0; i < preview.size(); i++) {
                assertTrue(Math.abs(preview.offset(i)) <= 86);
                assertTrue("xv*".contains(preview.symbol(i)));
                assertEquals("*".equals(preview.symbol(i)) ? 0x55FF55 : 0xFF5555, preview.color(i));
            }
            preview.update(ms + 99);
            assertEquals(first, preview.offset(0));
        }
        assertTrue(changes > 100);
    }
}
