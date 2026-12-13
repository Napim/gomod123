package me.napim.gomod.gui;

import java.util.Random;

/** Discrete compass updates for the settings preview only. Offsets are relative to the bar center. */
final class TrackingDevicePreview {
    private static final String[] SYMBOLS = {"x", "v", "*"};
    // Each row starts with a time in tenths of a second, followed by (symbol index, x) pairs.
    private static final int[][][] PATTERNS = {
        {
            {0, 0,-21, 0,-15}, {3, 0,-24, 0,-18}, {4, 0,-33, 0,-27},
            {5, 0,-36, 0,-30}, {7, 0,-30, 0,-24}, {9, 0,-27, 0,-21},
            {10, 0,-9, 0,-3}, {11, 0,-3, 0,6}, {12, 0,0, 0,9},
            {15, 0,3, 0,15}, {16, 0,0, 0,12}, {17, 0,-9, 0,6},
            {20, 0,-12, 0,6}, {22, 0,-12, 0,9}, {25, 0,-15, 0,9},
            {26, 0,-15, 0,12}, {27, 0,15, 0,42}, {28, 0,27, 0,57},
            {29, 0,30, 0,63}
        }, {
            {0, 0,-51, 0,-4, 2,4}, {2, 0,-51, 2,0, 0,9},
            {3, 0,-48, 2,0, 0,21}, {5, 0,-48, 2,0, 0,24},
            {6, 2,-66, 0,-39, 0,42}, {8, 2,-66, 0,-36, 0,42},
            {9, 2,-66, 0,-33, 0,42}, {11, 2,-69, 0,-24, 0,39},
            {12, 2,-69, 0,-21, 0,39}, {14, 2,-66, 0,-15, 0,39},
            {17, 0,24, 2,72}, {18, 0,30}, {21, 0,33}
        }, {
            {0, 2,-30, 1,60, 0,72}, {2, 2,-36, 1,57, 0,66},
            {4, 2,-36, 1,60, 0,69}, {5, 0,-9, 2,42}, {6, 0,21, 2,69},
            {8, 0,12, 2,63}, {10, 0,-6, 2,45}, {12, 1,-36, 1,-18, 0,15},
            {14, 1,-27, 1,-9, 0,24}, {16, 1,-21, 1,-3, 0,27},
            {19, 1,-24, 1,-6, 0,24}, {21, 1,-42, 1,-21, 0,9}
        }
    };

    private final Random random = new Random();
    private int pattern = -1;
    private int direction;
    private long start;
    private int[] frame;

    void update(long nowMs) {
        long tick = (nowMs - start) / 100;
        if (pattern < 0 || tick > PATTERNS[pattern][PATTERNS[pattern].length - 1][0] + 2) {
            pattern = pattern < 0 ? random.nextInt(PATTERNS.length)
                    : (pattern + 1 + random.nextInt(PATTERNS.length - 1)) % PATTERNS.length;
            direction = random.nextBoolean() ? 1 : -1;
            start = nowMs;
            tick = 0;
        }
        for (int[] step : PATTERNS[pattern]) {
            if (step[0] > tick) break;
            frame = step;
        }
    }

    int size() { return frame.length / 2; }
    String symbol(int i) { return SYMBOLS[frame[1 + i * 2]]; }
    int offset(int i) { return direction * frame[2 + i * 2]; }
    int color(int i) { return frame[1 + i * 2] == 2 ? 0x55FF55 : 0xFF5555; }
}
