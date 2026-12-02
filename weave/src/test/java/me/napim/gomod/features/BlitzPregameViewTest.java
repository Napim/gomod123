package me.napim.gomod.features;

import me.napim.gomod.features.BlitzPregameView.BlockCoord;
import me.napim.gomod.features.BlitzPregameView.BlockEditAction;
import me.napim.gomod.features.BlitzPregameView.MapPreset;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BlitzPregameViewTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    private File testPresetsFile;

    @Before
    public void setUp() throws Exception {
        testPresetsFile = tempFolder.newFile("pregame_view_presets.json");
        if (testPresetsFile.exists()) {
            assertTrue(testPresetsFile.delete());
        }
        BlitzPregameView.setPresetsFileOverrideForTests(testPresetsFile);
        BlitzPregameView.resetForTests();
    }

    @After
    public void tearDown() {
        BlitzPregameView.setPresetsFileOverrideForTests(null);
    }

    @Test
    public void caelumV2DefaultMatchesRequestedCoords() {
        MapPreset caelum = BlitzPregameView.getPreset("Caelum v2");
        assertNotNull(caelum);
        assertEquals(-2467, caelum.anchorX);
        assertEquals(97, caelum.anchorY);
        assertEquals(790, caelum.anchorZ);
        assertEquals(2, caelum.offsetX);
        assertEquals(48, caelum.offsetY);
        assertEquals(0, caelum.offsetZ);
        assertEquals(-2465, caelum.getTargetX());
        assertEquals(145, caelum.getTargetY());
        assertEquals(790, caelum.getTargetZ());

        assertEquals(caelum, BlitzPregameView.getPreset("caelumv2"));
        assertEquals(caelum, BlitzPregameView.getPreset("  CAELUM v2 "));
    }

    @Test
    public void peaksDefaultTranslatesLobbyCenterToArenaCenter() {
        MapPreset peaks = BlitzPregameView.getPreset("  PEAKS ");
        assertNotNull(peaks);
        assertEquals(-2544, peaks.anchorX);
        assertEquals(110, peaks.anchorY);
        assertEquals(759, peaks.anchorZ);
        assertEquals(-2438, peaks.getTargetX());
        assertEquals(46, peaks.getTargetY());
        assertEquals(759, peaks.getTargetZ());
        assertTrue(peaks.contains(-2544, 109, 759));
        assertFalse(peaks.contains(-2437, 45, 758));
    }

    @Test
    public void nudgeTargetAndBoundsNormalizationWork() {
        MapPreset caelum = BlitzPregameView.getPreset("Caelum v2");
        assertNotNull(caelum);

        caelum.nudge(-1, 3, 5);
        assertEquals(1, caelum.offsetX);
        assertEquals(51, caelum.offsetY);
        assertEquals(5, caelum.offsetZ);

        caelum.setTarget(-2460, 150, 795);
        assertEquals(7, caelum.offsetX);
        assertEquals(53, caelum.offsetY);
        assertEquals(5, caelum.offsetZ);

        caelum.setBounds(-2450, 110, 800, -2470, 95, 780);
        assertEquals(-2470, caelum.minX);
        assertEquals(95, caelum.minY);
        assertEquals(780, caelum.minZ);
        assertEquals(-2450, caelum.maxX);
        assertEquals(110, caelum.maxY);
        assertEquals(800, caelum.maxZ);
        assertTrue(caelum.contains(-2467, 97, 790));
        assertFalse(caelum.contains(-2471, 97, 790));
    }

    @Test
    public void blockEditsUndoClearAndJsonRoundTrip() {
        MapPreset caelum = BlitzPregameView.getPreset("Caelum v2");
        assertNotNull(caelum);

        BlockCoord wall = new BlockCoord(-2466, 99, 790);
        BlockCoord glassFloor = new BlockCoord(-2467, 96, 790);

        assertTrue(BlitzPregameView.applyBlockEdit(caelum, wall.x, wall.y, wall.z, BlockEditAction.Kind.HIDDEN));
        assertTrue(BlitzPregameView.applyBlockEdit(caelum, glassFloor.x, glassFloor.y, glassFloor.z, BlockEditAction.Kind.BARRIER));
        assertEquals(BlockEditAction.Kind.HIDDEN, caelum.getEditKind(wall));
        assertEquals(BlockEditAction.Kind.BARRIER, caelum.getEditKind(glassFloor));
        assertTrue(testPresetsFile.exists());

        BlockEditAction undone = BlitzPregameView.undoLastEdit();
        assertNotNull(undone);
        assertEquals(glassFloor, undone.pos);
        assertEquals(BlockEditAction.Kind.NONE, caelum.getEditKind(glassFloor));
        assertEquals(BlockEditAction.Kind.HIDDEN, caelum.getEditKind(wall));

        assertTrue(BlitzPregameView.applyBlockEdit(caelum, glassFloor.x, glassFloor.y, glassFloor.z, BlockEditAction.Kind.BARRIER));
        BlitzPregameView.resetForTests();
        BlitzPregameView.loadPresetsFromFile(testPresetsFile);

        MapPreset reloaded = BlitzPregameView.getPreset("Caelum v2");
        assertNotNull(reloaded);
        assertEquals(BlockEditAction.Kind.HIDDEN, reloaded.getEditKind(wall));
        assertEquals(BlockEditAction.Kind.BARRIER, reloaded.getEditKind(glassFloor));

        int cleared = BlitzPregameView.clearBlocks(reloaded);
        assertEquals(2, cleared);
        assertEquals(0, reloaded.hiddenBlocks.size());
        assertEquals(0, reloaded.barrierBlocks.size());
        assertNull(BlitzPregameView.undoLastEdit());
    }
}
