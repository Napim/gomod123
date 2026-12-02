package me.napim.gomod.gui;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.Assert.assertEquals;

public class SocialChatScreenshotPreviewTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void highResolutionPreviewPreservesAspectRatioAndDoesNotUpscaleSmallImages() throws Exception {
        File file = temp.newFile("screenshot.png");
        ImageIO.write(new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB), "png", file);
        BufferedImage large = SocialChatDraw.loadScreenshotThumbnail(file);
        assertEquals(796, large.getWidth());
        assertEquals(448, large.getHeight());

        ImageIO.write(new BufferedImage(128, 64, BufferedImage.TYPE_INT_RGB), "png", file);
        BufferedImage small = SocialChatDraw.loadScreenshotThumbnail(file);
        assertEquals(128, small.getWidth());
        assertEquals(64, small.getHeight());
    }
}
