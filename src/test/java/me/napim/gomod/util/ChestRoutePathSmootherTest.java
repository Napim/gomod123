package me.napim.gomod.util;

import me.napim.gomod.util.ChestRoutePathSmoother.Point3d;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Unit tests for smartphone-style chest route corner rounding and collinear point reduction.
 */
public final class ChestRoutePathSmootherTest {

    @Test
    public void roundsRightAngleHorizontalCornerSmoothlyAndSymmetrically() {
        List<Point3d> lTurn = Arrays.asList(
                new Point3d(0.0, 64.1875, 0.0),
                new Point3d(6.0, 64.1875, 0.0),
                new Point3d(6.0, 64.1875, 6.0)
        );

        List<Point3d> rounded = ChestRoutePathSmoother.roundHorizontalCornersCore(lTurn, null);
        assertTrue("Rounded corner should emit intermediate arc vertices", rounded.size() >= 7);
        assertPointNear(lTurn.get(0), rounded.get(0), 1e-6);
        assertPointNear(lTurn.get(2), rounded.get(rounded.size() - 1), 1e-6);

        // Straight approach and exit legs remain crisp; the sharp 90-degree vertex (6, 64.1875, 0) is replaced by a curve.
        assertEquals(0.0, rounded.get(1).z, 1e-6);
        assertTrue("Approach tangent should stop before corner", rounded.get(1).x > 4.0 && rounded.get(1).x < 6.0);
        assertEquals(6.0, rounded.get(rounded.size() - 2).x, 1e-6);
        assertTrue("Exit tangent should resume after corner",
                rounded.get(rounded.size() - 2).z > 0.0 && rounded.get(rounded.size() - 2).z < 2.0);

        // Every individual bend along the rounded curve should be gentle (< 18 degrees instead of 90 degrees).
        double maxTurnDeg = maxTurnAngleDegrees(rounded);
        assertTrue("Expected gentle turn steps (<18 deg) around rounded corner, got " + maxTurnDeg,
                maxTurnDeg < 18.0);

        // Curve midpoint should sit symmetrically inside the corner (like a smartphone corner fillet).
        Point3d mid = rounded.get(rounded.size() / 2);
        double dxFromCorner = 6.0 - mid.x;
        double dzFromCorner = mid.z - 0.0;
        assertEquals("Symmetric 90-deg corner fillet should have equal X and Z pull-in",
                dxFromCorner, dzFromCorner, 0.12);
        assertTrue("Corner pull-in should be visibly rounded (>0.25) yet tight (<0.65)",
                dxFromCorner > 0.25 && dxFromCorner < 0.65);
    }

    @Test
    public void shrinksCornerRadiusAutomaticallyWhenObstacleBlocksInnerArc() {
        List<Point3d> lTurn = Arrays.asList(
                new Point3d(0.0, 64.1875, 0.0),
                new Point3d(6.0, 64.1875, 0.0),
                new Point3d(6.0, 64.1875, 6.0)
        );
        // Simulate a pillar inside the corner occupying x <= 5.75 && z >= 0.25.
        ChestRoutePathSmoother.FilletClearance pillarGuard = (c0, c1, c2, c3, corner) -> {
            double midX = 0.125 * c0.x + 0.375 * c1.x + 0.375 * c2.x + 0.125 * c3.x;
            double midZ = 0.125 * c0.z + 0.375 * c1.z + 0.375 * c2.z + 0.125 * c3.z;
            return !(midX <= 5.75 && midZ >= 0.25);
        };

        List<Point3d> rounded = ChestRoutePathSmoother.roundHorizontalCornersCore(lTurn, pillarGuard);
        assertTrue("Tighter fillet should still emit rounded corner points around obstacle", rounded.size() >= 7);
        for (Point3d p : rounded) {
            assertFalse("Rounded arc must stay clear of obstacle inside corner", p.x <= 5.75 && p.z >= 0.25);
        }
    }

    @Test
    public void adjacentShortSegmentsNeverOverlapOrReverse() {
        List<Point3d> zigZag = Arrays.asList(
                new Point3d(0.0, 64.1875, 0.0),
                new Point3d(0.6, 64.1875, 0.0),
                new Point3d(0.6, 64.1875, 0.5),
                new Point3d(1.2, 64.1875, 0.5),
                new Point3d(1.2, 64.1875, 1.1)
        );

        List<Point3d> rounded = ChestRoutePathSmoother.roundHorizontalCornersCore(zigZag, null);
        assertPointNear(zigZag.get(0), rounded.get(0), 1e-6);
        assertPointNear(zigZag.get(zigZag.size() - 1), rounded.get(rounded.size() - 1), 1e-6);

        // Monotonic forward progress in both X and Z proves adjacent fillets never overlap or backtrack.
        for (int i = 1; i < rounded.size(); i++) {
            Point3d prev = rounded.get(i - 1);
            Point3d cur = rounded.get(i);
            assertTrue("X must not reverse at index " + i, cur.x >= prev.x - 1e-6);
            assertTrue("Z must not reverse at index " + i, cur.z >= prev.z - 1e-6);
            assertTrue("Segments should be non-degenerate", cur.distanceTo(prev) > 1e-3);
        }
    }

    @Test
    public void hairpinTurnStaysCloseToChestCheckpoint() {
        Point3d chestSpot = new Point3d(5.0, 64.1875, 0.0);
        List<Point3d> hairpin = Arrays.asList(
                new Point3d(0.0, 64.1875, 0.0),
                chestSpot,
                new Point3d(0.0, 64.1875, 0.5)
        );

        List<Point3d> rounded = ChestRoutePathSmoother.roundHorizontalCornersCore(hairpin, null);
        double minDistToChest = Double.MAX_VALUE;
        for (Point3d p : rounded) {
            minDistToChest = Math.min(minDistToChest, p.distanceTo(chestSpot));
        }
        assertTrue("Hairpin U-turn should still reach near the chest checkpoint (<0.35 blocks), got " + minDistToChest,
                minDistToChest < 0.35);
    }

    @Test
    public void simplifiesCollinearRunsWithoutFlatteningRoundedCorners() {
        List<Point3d> dense = new ArrayList<Point3d>();
        for (int i = 0; i <= 25; i++) {
            dense.add(new Point3d(i * 0.2, 64.1875, 0.0));
        }
        for (int i = 1; i <= 25; i++) {
            dense.add(new Point3d(5.0, 64.1875, i * 0.2));
        }

        List<Point3d> simplified = ChestRoutePathSmoother.simplifyCollinearCore(dense, 0.008);
        assertEquals("Two straight segments should simplify to exact 3 corner points", 3, simplified.size());

        List<Point3d> rounded = ChestRoutePathSmoother.roundHorizontalCornersCore(simplified, null);
        List<Point3d> resimplified = ChestRoutePathSmoother.simplifyCollinearCore(rounded, 0.008);
        assertEquals("Rounded corner arc points should survive collinear simplification",
                rounded.size(), resimplified.size());
    }

    @Test
    public void roundsVerticalStepCornersWithoutDoubleSubdividingSmoothHorizontalCurves() {
        // 1-block step up: flat -> vertical rise -> flat
        List<Point3d> stepUp = Arrays.asList(
                new Point3d(0.0, 64.1875, 0.0),
                new Point3d(1.9, 64.1875, 0.0),
                new Point3d(1.9, 65.1875, 0.0),
                new Point3d(5.0, 65.1875, 0.0)
        );

        List<Point3d> roundedStep = ChestRoutePathSmoother.round3dCornersCore(stepUp, null);
        assertTrue("Step corners should be rounded", roundedStep.size() > stepUp.size());
        double maxTurnDeg = maxTurnAngleDegrees(roundedStep);
        assertTrue("Expected smooth vertical transition (<22 deg per step), got " + maxTurnDeg,
                maxTurnDeg < 22.0);
        // Top bevel over the block corner (x >= 2.0) must stay cleanly above block top y = 65.0.
        for (Point3d p : roundedStep) {
            if (p.x >= 2.0) {
                assertTrue("Upper step bevel must stay above solid block top 65.0, got y=" + p.y + " at x=" + p.x,
                        p.y > 65.01);
            }
        }

        // Already-rounded horizontal corner should NOT be re-subdivided by round3dCorners.
        List<Point3d> flatTurn = Arrays.asList(
                new Point3d(0.0, 64.1875, 0.0),
                new Point3d(6.0, 64.1875, 0.0),
                new Point3d(6.0, 64.1875, 6.0)
        );
        List<Point3d> roundedXZ = ChestRoutePathSmoother.roundHorizontalCornersCore(flatTurn, null);
        List<Point3d> after3d = ChestRoutePathSmoother.round3dCornersCore(roundedXZ, null);
        assertEquals("Already-smooth horizontal arc should not be inflated by 3D pass",
                roundedXZ.size(), after3d.size());
    }

    @Test
    public void longRouteStaysFastAndCompact() {
        List<Point3d> checkpoints = new ArrayList<Point3d>();
        double x = 0.0;
        double z = 0.0;
        for (int i = 0; i < 100; i++) {
            checkpoints.add(new Point3d(x, 64.1875 + (i % 3), z));
            if (i % 2 == 0) {
                x += 3.0;
            } else {
                z += 3.0;
            }
        }

        long t0 = System.nanoTime();
        List<Point3d> rounded = ChestRoutePathSmoother.roundHorizontalCornersCore(checkpoints, null);
        List<Point3d> simplified = ChestRoutePathSmoother.simplifyCollinearCore(rounded, 0.008);
        List<Point3d> finalPath = ChestRoutePathSmoother.round3dCornersCore(simplified, null);
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;

        assertTrue("100-checkpoint route smoothing should finish rapidly (<100ms), took " + elapsedMs + "ms",
                elapsedMs < 100L);
        assertTrue("Vertex count should remain compact (<1200) to avoid render overhead, got " + finalPath.size(),
                finalPath.size() < 1200);
        assertTrue("Rounded route should stay smoothly curved", maxTurnAngleDegrees(finalPath) < 25.0);
    }

    @Test
    public void shrinksHalfSlabDropCornerFilletWhenPaddedSlabAabbIsGuarded() {
        // Mirrors Hamani #4 -> #5 drop off a lower half-slab (slab occupies x in [41,42], y in [44.0,44.5], z in [26,27]).
        List<Point3d> dropPath = Arrays.asList(
                new Point3d(41.5, 44.6875, 26.8),
                new Point3d(42.09, 44.6875, 26.52),
                new Point3d(42.09, 42.6875, 26.52),
                new Point3d(42.7, 42.6875, 25.9)
        );

        final double pad = 0.08;
        ChestRoutePathSmoother.FilletClearance slabGuard = (c0, c1, c2, c3, corner) -> {
            for (int s = 0; s <= 12; s++) {
                double t = s / 12.0;
                double u = 1.0 - t;
                double b0 = u * u * u;
                double b1 = 3.0 * u * u * t;
                double b2 = 3.0 * u * t * t;
                double b3 = t * t * t;
                double px = b0 * c0.x + b1 * c1.x + b2 * c2.x + b3 * c3.x;
                double py = b0 * c0.y + b1 * c1.y + b2 * c2.y + b3 * c3.y;
                double pz = b0 * c0.z + b1 * c1.z + b2 * c2.z + b3 * c3.z;
                if (px >= 41.0 - pad && px <= 42.0 + pad
                        && py >= 44.0 - pad && py <= 44.5 + pad
                        && pz >= 26.0 - pad && pz <= 27.0 + pad) {
                    return false;
                }
            }
            return true;
        };

        List<Point3d> rounded = ChestRoutePathSmoother.round3dCornersCore(dropPath, slabGuard);
        assertTrue("Should still round the drop corner without falling back to zero-curve", rounded.size() > dropPath.size());
        for (Point3d p : rounded) {
            boolean insideSlabPad = p.x >= 41.0 - pad && p.x <= 42.0 + pad
                    && p.y >= 44.0 - pad && p.y <= 44.5 + pad
                    && p.z >= 26.0 - pad && p.z <= 27.0 + pad;
            assertFalse("Drop fillet must stay clear of padded half-slab AABB at "
                    + p.x + "," + p.y + "," + p.z, insideSlabPad);
        }
    }

    @Test
    public void computesUnitRibbonTangentsAndBoundedMitersWithoutNaN() {
        double[] xs = {0.0, 4.0, 4.0, 4.0, 0.0};
        double[] ys = {64.0, 64.0, 64.0, 64.0, 64.0};
        double[] zs = {0.0, 0.0, 4.0, 4.0, 4.0};
        double[] tx = new double[xs.length];
        double[] ty = new double[xs.length];
        double[] tz = new double[xs.length];
        double[] miters = new double[xs.length];

        GlowTrailRenderer.computeTangentsAndMiters(xs, ys, zs, tx, ty, tz, miters);

        for (int i = 0; i < xs.length; i++) {
            double len = Math.sqrt(tx[i] * tx[i] + ty[i] * ty[i] + tz[i] * tz[i]);
            assertEquals("Tangent at index " + i + " must be unit length", 1.0, len, 1e-6);
            assertFalse(Double.isNaN(miters[i]) || Double.isInfinite(miters[i]));
            assertTrue("Miter scale must be bounded in [1.0, 1.45], got " + miters[i],
                    miters[i] >= 1.0 - 1e-6 && miters[i] <= 1.45 + 1e-6);
        }
        // Symmetric 90-degree corner at index 1 should produce 45-degree bisector and sqrt(2) miter scale (~1.414).
        assertEquals(Math.sqrt(0.5), tx[1], 1e-6);
        assertEquals(Math.sqrt(0.5), tz[1], 1e-6);
        assertEquals(Math.sqrt(2.0), miters[1], 1e-3);
    }

    private static double maxTurnAngleDegrees(List<Point3d> pts) {
        double maxDeg = 0.0;
        for (int i = 1; i < pts.size() - 1; i++) {
            Point3d a = pts.get(i - 1);
            Point3d b = pts.get(i);
            Point3d c = pts.get(i + 1);
            double ax = b.x - a.x, ay = b.y - a.y, az = b.z - a.z;
            double bx = c.x - b.x, by = c.y - b.y, bz = c.z - b.z;
            double la = Math.sqrt(ax * ax + ay * ay + az * az);
            double lb = Math.sqrt(bx * bx + by * by + bz * bz);
            if (la < 1e-6 || lb < 1e-6) {
                continue;
            }
            double dot = Math.max(-1.0, Math.min(1.0, (ax * bx + ay * by + az * bz) / (la * lb)));
            double deg = Math.toDegrees(Math.acos(dot));
            if (deg > maxDeg) {
                maxDeg = deg;
            }
        }
        return maxDeg;
    }

    private static void assertPointNear(Point3d expected, Point3d actual, double eps) {
        assertEquals(expected.x, actual.x, eps);
        assertEquals(expected.y, actual.y, eps);
        assertEquals(expected.z, actual.z, eps);
    }
}
