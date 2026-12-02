package me.napim.gomod.features;

import java.awt.image.BufferedImage;

final class SkinLayerCoverage {
    static final int HEAD = 1;
    static final int BODY = 1 << 1;
    static final int RIGHT_ARM = 1 << 2;
    static final int LEFT_ARM = 1 << 3;
    static final int RIGHT_LEG = 1 << 4;
    static final int LEFT_LEG = 1 << 5;

    private SkinLayerCoverage() {
    }

    static int emptyLayers(BufferedImage image) {
        if (image == null || image.getWidth() != 64 || image.getHeight() != 64) return 0;
        int mask = 0;
        // The arm rectangles cover both the standard and slim arm UVs.
        if (empty(image, 32, 0, 32, 16)) mask |= HEAD;
        if (empty(image, 16, 32, 24, 16)) mask |= BODY;
        if (empty(image, 40, 32, 16, 16)) mask |= RIGHT_ARM;
        if (empty(image, 48, 48, 16, 16)) mask |= LEFT_ARM;
        if (empty(image, 0, 32, 16, 16)) mask |= RIGHT_LEG;
        if (empty(image, 0, 48, 16, 16)) mask |= LEFT_LEG;
        return mask;
    }

    private static boolean empty(BufferedImage image, int x, int y, int width, int height) {
        for (int row = y; row < y + height; row++) {
            for (int col = x; col < x + width; col++) {
                if ((image.getRGB(col, row) >>> 24) != 0) return false;
            }
        }
        return true;
    }
}
