package me.napim.gomod.util;

import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * Polyline path processing for chest routes:
 * - eye-height wall avoidance subdivision ({@link #smooth})
 * - smartphone-style continuous corner fillets ({@link #roundHorizontalCorners}, {@link #round3dCorners})
 * - collinear point reduction ({@link #simplifyCollinear}) so rounded routes stay lightweight at render time
 */
public final class ChestRoutePathSmoother {

    private static final double EYE = 1.62;
    private static final double MIN_SEG = 0.42;
    private static final double REACH_EPS = 0.35;
    private static final int MAX_DEPTH = 14;

    /**
     * Cubic Bezier handle ratio (0.62 gives a continuous smartphone/squircle-like ease into and out of turns,
     * keeping straightaways crisp while curving smoothly around the corner).
     */
    private static final double CORNER_TENSION = 0.62;
    private static final double MAX_HORIZONTAL_SETBACK = 1.35;
    private static final double MAX_VERTICAL_SETBACK = 0.55;
    private static final double MAX_HORIZONTAL_SEGMENT_FRACTION = 0.44;
    private static final double MAX_3D_SEGMENT_FRACTION = 0.42;
    private static final double MAX_HORIZONTAL_APEX_PULL = 0.60;
    private static final double MIN_HORIZONTAL_TURN_RAD = Math.toRadians(10.0);
    private static final double MIN_3D_TURN_RAD = Math.toRadians(24.0);
    private static final double HAIRPIN_TAPER_START_RAD = Math.toRadians(125.0);
    private static final double TARGET_RAD_PER_ARC_STEP = Math.toRadians(13.0);
    private static final double[] CLEARANCE_SCALES = {1.0, 0.72, 0.48, 0.28, 0.14};
    /** Minimum 3D cushion around solid blocks / half-slabs so the feathered ribbon never clips a corner. */
    private static final double SOLID_BLOCK_PAD = 0.095;
    private static final double TIGHT_BLOCK_PAD = 0.045;

    /** Pure-Java 3D point used by the shared corner-rounding geometry core and unit tests. */
    static final class Point3d {
        final double x;
        final double y;
        final double z;

        Point3d(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        double distanceTo(Point3d other) {
            double dx = this.x - other.x;
            double dy = this.y - other.y;
            double dz = this.z - other.z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    /** Optional clearance check for a proposed cubic Bezier corner fillet. */
    interface FilletClearance {
        boolean isClear(Point3d c0, Point3d c1, Point3d c2, Point3d c3, Point3d corner);
    }

    private ChestRoutePathSmoother() {
    }

    public static List<Vec3> smooth(World world, List<Vec3> keyframes) {
        if (world == null || keyframes == null || keyframes.size() < 2) {
            return keyframes == null ? new ArrayList<>() : new ArrayList<>(keyframes);
        }
        List<Vec3> out = new ArrayList<>();
        for (int i = 0; i < keyframes.size() - 1; i++) {
            Vec3 a = keyframes.get(i);
            Vec3 b = keyframes.get(i + 1);
            List<Vec3> seg = expand(world, a, b, 0);
            if (i == 0) {
                out.addAll(seg);
            } else {
                if (!seg.isEmpty() && !out.isEmpty()
                        && nearlySameVec(out.get(out.size() - 1), seg.get(0))) {
                    seg.remove(0);
                }
                out.addAll(seg);
            }
        }
        return out;
    }

    /**
     * Rounds horizontal (XZ) turns at interior checkpoints using smooth smartphone-style cubic Bezier fillets.
     * Straight legs stay crisp; turns ease smoothly into and out of the bend without cutting through walls.
     */
    public static List<Vec3> roundHorizontalCorners(World world, List<Vec3> path) {
        if (path == null || path.size() < 3) {
            return copyVecPath(path);
        }
        FilletClearance clearance = world == null ? null : (c0, c1, c2, c3, corner) -> {
            double curSnapped = RouteGroundSnap.snapRouteTopY(world, corner.x, corner.z, corner.y);
            boolean cornerAirborne = (corner.y - curSnapped) > 0.40;
            return isHorizontalFilletClear(world, c0, c1, c2, c3, cornerAirborne);
        };
        return toVec3List(roundHorizontalCornersCore(toPointList(path), clearance));
    }

    /**
     * Rounds remaining sharp 3D turns (such as vertical stair/ledge transitions and any unrounded bends)
     * with smooth fillets while staying clear of solid blocks.
     */
    public static List<Vec3> round3dCorners(World world, List<Vec3> path) {
        if (path == null || path.size() < 3) {
            return copyVecPath(path);
        }
        FilletClearance clearance = world == null ? null : (c0, c1, c2, c3, corner) -> {
            double pad = RouteGroundSnap.isPointNearSolidBlock(world, corner.x, corner.y, corner.z, SOLID_BLOCK_PAD)
                    ? TIGHT_BLOCK_PAD
                    : SOLID_BLOCK_PAD;
            return isCubicFilletClearOfSolidBlocks(world, c0, c1, c2, c3, pad);
        };
        return toVec3List(round3dCornersCore(toPointList(path), clearance));
    }

    /**
     * Removes redundant collinear points along straight runs (Douglas-Peucker in 3D),
     * preserving rounded curves and vertical steps within {@code maxDeviation} blocks.
     */
    public static List<Vec3> simplifyCollinear(List<Vec3> path, double maxDeviation) {
        if (path == null || path.size() < 3) {
            return copyVecPath(path);
        }
        return toVec3List(simplifyCollinearCore(toPointList(path), maxDeviation));
    }

    static List<Point3d> roundHorizontalCornersCore(List<Point3d> path, FilletClearance clearance) {
        if (path == null || path.size() < 3) {
            return copyPointPath(path);
        }
        List<Point3d> src = deduplicateConsecutive(path);
        int n = src.size();
        if (n < 3) {
            return src;
        }
        List<Point3d> out = new ArrayList<>(n * 2);
        appendDedup(out, src.get(0));

        for (int i = 1; i < n - 1; i++) {
            Point3d prev = src.get(i - 1);
            Point3d cur = src.get(i);
            Point3d next = src.get(i + 1);

            double inDx = cur.x - prev.x;
            double inDz = cur.z - prev.z;
            double outDx = next.x - cur.x;
            double outDz = next.z - cur.z;
            double lenInXZ = Math.sqrt(inDx * inDx + inDz * inDz);
            double lenOutXZ = Math.sqrt(outDx * outDx + outDz * outDz);
            if (lenInXZ < 0.20 || lenOutXZ < 0.20) {
                appendDedup(out, cur);
                continue;
            }

            double dot = clampUnit((inDx * outDx + inDz * outDz) / (lenInXZ * lenOutXZ));
            double turnAngle = Math.acos(dot);
            if (turnAngle < MIN_HORIZONTAL_TURN_RAD) {
                appendDedup(out, cur);
                continue;
            }

            double baseSetback = Math.min(MAX_HORIZONTAL_SETBACK,
                    MAX_HORIZONTAL_SEGMENT_FRACTION * Math.min(lenInXZ, lenOutXZ));
            if (turnAngle > HAIRPIN_TAPER_START_RAD) {
                double hairpinFactor = Math.max(0.22,
                        (Math.PI - turnAngle) / (Math.PI - HAIRPIN_TAPER_START_RAD));
                baseSetback *= hairpinFactor;
            }
            double halfSin = Math.sin(turnAngle * 0.5);
            if (halfSin > 1e-4) {
                double alpha = 0.125 + 0.375 * (1.0 - CORNER_TENSION);
                double maxSetbackForApex = MAX_HORIZONTAL_APEX_PULL / (2.0 * alpha * halfSin);
                baseSetback = Math.min(baseSetback, maxSetbackForApex);
            }
            if (baseSetback < 0.08) {
                appendDedup(out, cur);
                continue;
            }

            double chosenSetback = pickClearSetback(
                    clearance, prev, cur, next, lenInXZ, lenOutXZ, baseSetback, 0.08);
            if (chosenSetback < 0.08) {
                appendDedup(out, cur);
                continue;
            }

            Point3d tIn = lerp(cur, prev, chosenSetback / lenInXZ);
            Point3d tOut = lerp(cur, next, chosenSetback / lenOutXZ);
            int segs = arcSegmentCount(turnAngle, 8);
            appendCubicFillet(out, tIn, cur, tOut, segs);
        }

        appendDedup(out, src.get(n - 1));
        return out;
    }

    static List<Point3d> round3dCornersCore(List<Point3d> path, FilletClearance clearance) {
        if (path == null || path.size() < 3) {
            return copyPointPath(path);
        }
        List<Point3d> src = deduplicateConsecutive(path);
        int n = src.size();
        if (n < 3) {
            return src;
        }
        List<Point3d> out = new ArrayList<>(n * 2);
        appendDedup(out, src.get(0));

        for (int i = 1; i < n - 1; i++) {
            Point3d prev = src.get(i - 1);
            Point3d cur = src.get(i);
            Point3d next = src.get(i + 1);

            double inDx = cur.x - prev.x;
            double inDy = cur.y - prev.y;
            double inDz = cur.z - prev.z;
            double outDx = next.x - cur.x;
            double outDy = next.y - cur.y;
            double outDz = next.z - cur.z;

            double lenIn = Math.sqrt(inDx * inDx + inDy * inDy + inDz * inDz);
            double lenOut = Math.sqrt(outDx * outDx + outDy * outDy + outDz * outDz);
            if (lenIn < 0.12 || lenOut < 0.12) {
                appendDedup(out, cur);
                continue;
            }

            double dot = clampUnit((inDx * outDx + inDy * outDy + inDz * outDz) / (lenIn * lenOut));
            double turnAngle = Math.acos(dot);
            if (turnAngle < MIN_3D_TURN_RAD) {
                appendDedup(out, cur);
                continue;
            }

            boolean verticalBend = (Math.abs(inDy) / lenIn > 0.15) || (Math.abs(outDy) / lenOut > 0.15);
            double maxSetback = verticalBend ? MAX_VERTICAL_SETBACK : MAX_HORIZONTAL_SETBACK;
            double baseSetback = Math.min(maxSetback,
                    MAX_3D_SEGMENT_FRACTION * Math.min(lenIn, lenOut));
            if (turnAngle > HAIRPIN_TAPER_START_RAD) {
                double hairpinFactor = Math.max(0.22,
                        (Math.PI - turnAngle) / (Math.PI - HAIRPIN_TAPER_START_RAD));
                baseSetback *= hairpinFactor;
            }
            if (baseSetback < 0.05) {
                appendDedup(out, cur);
                continue;
            }

            double chosenSetback = pickClearSetback(
                    clearance, prev, cur, next, lenIn, lenOut, baseSetback, 0.05);
            if (chosenSetback < 0.05) {
                appendDedup(out, cur);
                continue;
            }

            Point3d tIn = lerp(cur, prev, chosenSetback / lenIn);
            Point3d tOut = lerp(cur, next, chosenSetback / lenOut);
            int segs = arcSegmentCount(turnAngle, verticalBend ? 6 : 8);
            appendCubicFillet(out, tIn, cur, tOut, segs);
        }

        appendDedup(out, src.get(n - 1));
        return out;
    }

    static List<Point3d> simplifyCollinearCore(List<Point3d> path, double maxDeviation) {
        if (path == null || path.size() < 3) {
            return copyPointPath(path);
        }
        List<Point3d> src = deduplicateConsecutive(path);
        int n = src.size();
        if (n < 3) {
            return src;
        }
        double tolSq = Math.max(1e-8, maxDeviation * maxDeviation);
        boolean[] keep = new boolean[n];
        keep[0] = true;
        keep[n - 1] = true;
        markDouglasPeucker(src, 0, n - 1, tolSq, keep);

        List<Point3d> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (keep[i]) {
                out.add(src.get(i));
            }
        }
        return out;
    }

    private static double pickClearSetback(FilletClearance clearance, Point3d prev, Point3d cur, Point3d next,
                                           double lenIn, double lenOut, double baseSetback, double minSetback) {
        if (clearance == null) {
            return baseSetback;
        }
        for (double scale : CLEARANCE_SCALES) {
            double d = baseSetback * scale;
            if (d < minSetback) {
                break;
            }
            Point3d tIn = lerp(cur, prev, d / lenIn);
            Point3d tOut = lerp(cur, next, d / lenOut);
            Point3d c1 = lerp(tIn, cur, CORNER_TENSION);
            Point3d c2 = lerp(tOut, cur, CORNER_TENSION);
            if (clearance.isClear(tIn, c1, c2, tOut, cur)) {
                return d;
            }
        }
        return 0.0;
    }

    private static void markDouglasPeucker(List<Point3d> pts, int start, int end, double tolSq, boolean[] keep) {
        if (end <= start + 1) {
            return;
        }
        Point3d a = pts.get(start);
        Point3d b = pts.get(end);
        double maxDistSq = -1.0;
        int farthest = -1;
        for (int i = start + 1; i < end; i++) {
            double dSq = pointToSegmentDistSq(pts.get(i), a, b);
            if (dSq > maxDistSq) {
                maxDistSq = dSq;
                farthest = i;
            }
        }
        if (farthest > start && maxDistSq > tolSq) {
            keep[farthest] = true;
            markDouglasPeucker(pts, start, farthest, tolSq, keep);
            markDouglasPeucker(pts, farthest, end, tolSq, keep);
        }
    }

    private static double pointToSegmentDistSq(Point3d p, Point3d a, Point3d b) {
        double abx = b.x - a.x;
        double aby = b.y - a.y;
        double abz = b.z - a.z;
        double apx = p.x - a.x;
        double apy = p.y - a.y;
        double apz = p.z - a.z;
        double abLenSq = abx * abx + aby * aby + abz * abz;
        double t;
        if (abLenSq < 1e-12) {
            t = 0.0;
        } else {
            t = (apx * abx + apy * aby + apz * abz) / abLenSq;
            if (t < 0.0) {
                t = 0.0;
            } else if (t > 1.0) {
                t = 1.0;
            }
        }
        double cx = a.x + abx * t - p.x;
        double cy = a.y + aby * t - p.y;
        double cz = a.z + abz * t - p.z;
        return cx * cx + cy * cy + cz * cz;
    }

    private static boolean isHorizontalFilletClear(World world, Point3d c0, Point3d c1, Point3d c2, Point3d c3,
                                                   boolean cornerAirborne) {
        Point3d p25 = evalCubic(c0, c1, c2, c3, 0.25);
        Point3d p50 = evalCubic(c0, c1, c2, c3, 0.50);
        Point3d p75 = evalCubic(c0, c1, c2, c3, 0.75);
        if (cornerAirborne) {
            return !isInsideSolidBlock(world, p25)
                    && !isInsideSolidBlock(world, p50)
                    && !isInsideSolidBlock(world, p75);
        }
        double s0 = RouteGroundSnap.snapRouteTopY(world, c0.x, c0.z, c0.y);
        double s50 = groundedCornerSampleYOrNaN(world, p50);
        if (Double.isNaN(s50)
                || Double.isNaN(groundedCornerSampleYOrNaN(world, p25))
                || Double.isNaN(groundedCornerSampleYOrNaN(world, p75))) {
            return false;
        }
        double s3 = RouteGroundSnap.snapRouteTopY(world, c3.x, c3.z, c3.y);
        return isKneeRayClear(world, c0.x, s0, c0.z, p50.x, s50, p50.z)
                && isKneeRayClear(world, p50.x, s50, p50.z, c3.x, s3, c3.z);
    }

    private static double groundedCornerSampleYOrNaN(World world, Point3d sample) {
        double snapped = RouteGroundSnap.snapRouteTopY(world, sample.x, sample.z, sample.y);
        if (Math.abs(snapped - sample.y) > 1.25) {
            return Double.NaN;
        }
        Point3d raised = new Point3d(sample.x, snapped + 0.15, sample.z);
        return isInsideSolidBlock(world, raised) ? Double.NaN : snapped;
    }

    private static boolean isKneeRayClear(World world,
                                          double ax, double ay, double az,
                                          double bx, double by, double bz) {
        double rayY = Math.max(ay, by) + 0.35;
        Vec3 start = new Vec3(ax, rayY, az);
        Vec3 end = new Vec3(bx, rayY, bz);
        MovingObjectPosition hit = world.rayTraceBlocks(start, end, false, true, false);
        return hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK;
    }

    private static boolean isCubicFilletClearOfSolidBlocks(World world, Point3d c0, Point3d c1, Point3d c2, Point3d c3,
                                                         double pad) {
        final int checks = 6;
        Point3d prev = c0;
        for (int s = 1; s <= checks; s++) {
            Point3d next = evalCubic(c0, c1, c2, c3, s / (double) checks);
            if (RouteGroundSnap.isSegmentNearSolidBlock(world, prev.x, prev.y, prev.z, next.x, next.y, next.z, pad)) {
                return false;
            }
            prev = next;
        }
        return true;
    }

    private static boolean isInsideSolidBlock(World world, Point3d pt) {
        if (world == null || pt == null) {
            return false;
        }
        return RouteGroundSnap.isPointNearSolidBlock(world, pt.x, pt.y, pt.z, TIGHT_BLOCK_PAD);
    }

    private static int arcSegmentCount(double turnAngleRad, int maxSegs) {
        int segs = (int) Math.ceil(turnAngleRad / TARGET_RAD_PER_ARC_STEP);
        if (segs < 4) {
            segs = 4;
        }
        // Prefer an even segment count so t = 0.5 (the corner apex) is always sampled symmetrically.
        if ((segs & 1) != 0) {
            segs++;
        }
        int evenMax = (maxSegs & 1) != 0 ? Math.max(2, maxSegs - 1) : maxSegs;
        return Math.min(segs, evenMax);
    }

    private static void appendCubicFillet(List<Point3d> out, Point3d tIn, Point3d corner, Point3d tOut, int segments) {
        Point3d c1 = lerp(tIn, corner, CORNER_TENSION);
        Point3d c2 = lerp(tOut, corner, CORNER_TENSION);
        appendDedup(out, tIn);
        for (int s = 1; s < segments; s++) {
            double t = s / (double) segments;
            appendDedup(out, evalCubic(tIn, c1, c2, tOut, t));
        }
        appendDedup(out, tOut);
    }

    private static Point3d evalCubic(Point3d c0, Point3d c1, Point3d c2, Point3d c3, double t) {
        double u = 1.0 - t;
        double uu = u * u;
        double tt = t * t;
        double b0 = uu * u;
        double b1 = 3.0 * uu * t;
        double b2 = 3.0 * u * tt;
        double b3 = tt * t;
        return new Point3d(
                b0 * c0.x + b1 * c1.x + b2 * c2.x + b3 * c3.x,
                b0 * c0.y + b1 * c1.y + b2 * c2.y + b3 * c3.y,
                b0 * c0.z + b1 * c1.z + b2 * c2.z + b3 * c3.z
        );
    }

    private static Point3d lerp(Point3d a, Point3d b, double t) {
        return new Point3d(
                a.x + (b.x - a.x) * t,
                a.y + (b.y - a.y) * t,
                a.z + (b.z - a.z) * t
        );
    }

    private static double clampUnit(double v) {
        if (v < -1.0) {
            return -1.0;
        }
        if (v > 1.0) {
            return 1.0;
        }
        return v;
    }

    private static List<Point3d> toPointList(List<Vec3> path) {
        List<Point3d> pts = new ArrayList<>(path.size());
        for (Vec3 v : path) {
            if (v != null) {
                pts.add(new Point3d(v.xCoord, v.yCoord, v.zCoord));
            }
        }
        return pts;
    }

    private static List<Vec3> toVec3List(List<Point3d> path) {
        List<Vec3> out = new ArrayList<>(path.size());
        for (Point3d p : path) {
            out.add(new Vec3(p.x, p.y, p.z));
        }
        return out;
    }

    private static List<Vec3> copyVecPath(List<Vec3> path) {
        if (path == null) {
            return new ArrayList<>();
        }
        List<Vec3> copy = new ArrayList<>(path.size());
        for (Vec3 v : path) {
            if (v != null) {
                copy.add(new Vec3(v.xCoord, v.yCoord, v.zCoord));
            }
        }
        return copy;
    }

    private static List<Point3d> copyPointPath(List<Point3d> path) {
        if (path == null) {
            return new ArrayList<>();
        }
        List<Point3d> copy = new ArrayList<>(path.size());
        for (Point3d p : path) {
            if (p != null) {
                copy.add(new Point3d(p.x, p.y, p.z));
            }
        }
        return copy;
    }

    private static List<Point3d> deduplicateConsecutive(List<Point3d> path) {
        List<Point3d> out = new ArrayList<>(path.size());
        for (Point3d p : path) {
            if (p != null) {
                appendDedup(out, p);
            }
        }
        return out;
    }

    private static void appendDedup(List<Point3d> out, Point3d pt) {
        if (pt == null) {
            return;
        }
        if (!out.isEmpty() && nearlySamePoint(out.get(out.size() - 1), pt)) {
            return;
        }
        out.add(pt);
    }

    private static boolean nearlySamePoint(Point3d a, Point3d b) {
        double dx = a.x - b.x;
        double dy = a.y - b.y;
        double dz = a.z - b.z;
        return dx * dx + dy * dy + dz * dz < 0.0004;
    }

    private static boolean nearlySameVec(Vec3 a, Vec3 b) {
        double dx = a.xCoord - b.xCoord;
        double dy = a.yCoord - b.yCoord;
        double dz = a.zCoord - b.zCoord;
        return dx * dx + dy * dy + dz * dz < 0.0004;
    }

    private static List<Vec3> expand(World world, Vec3 a, Vec3 b, int depth) {
        if (a.distanceTo(b) < MIN_SEG || depth > MAX_DEPTH || segmentClear(world, a, b)) {
            List<Vec3> two = new ArrayList<>(2);
            two.add(a);
            two.add(b);
            return two;
        }
        Vec3 mid = snapMid(world, a, b);
        List<Vec3> left = expand(world, a, mid, depth + 1);
        List<Vec3> right = expand(world, mid, b, depth + 1);
        List<Vec3> out = new ArrayList<>(left.size() + right.size());
        out.addAll(left);
        if (!out.isEmpty() && !right.isEmpty()) {
            out.remove(out.size() - 1);
        }
        out.addAll(right);
        return out;
    }

    private static boolean segmentClear(World world, Vec3 a, Vec3 b) {
        if (!singleEyeRayClear(world, a, b)) {
            return false;
        }
        // Offset parallel rays in XZ so thin walls / block edges don't read as "clear" on the center ray only.
        double dx = b.xCoord - a.xCoord;
        double dz = b.zCoord - a.zCoord;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.08) {
            return true;
        }
        double px = (-dz / len) * 0.28;
        double pz = (dx / len) * 0.28;
        Vec3 aL = new Vec3(a.xCoord + px, a.yCoord, a.zCoord + pz);
        Vec3 bL = new Vec3(b.xCoord + px, b.yCoord, b.zCoord + pz);
        Vec3 aR = new Vec3(a.xCoord - px, a.yCoord, a.zCoord - pz);
        Vec3 bR = new Vec3(b.xCoord - px, b.yCoord, b.zCoord - pz);
        return singleEyeRayClear(world, aL, bL) && singleEyeRayClear(world, aR, bR);
    }

    private static boolean singleEyeRayClear(World world, Vec3 feetA, Vec3 feetB) {
        Vec3 eyeA = new Vec3(feetA.xCoord, feetA.yCoord + EYE, feetA.zCoord);
        Vec3 eyeB = new Vec3(feetB.xCoord, feetB.yCoord + EYE, feetB.zCoord);
        MovingObjectPosition hit = world.rayTraceBlocks(eyeA, eyeB, false, true, false);
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            return true;
        }
        double dHit = eyeA.distanceTo(hit.hitVec);
        double dTot = eyeA.distanceTo(eyeB);
        return dHit >= dTot - REACH_EPS;
    }

    private static Vec3 snapMid(World world, Vec3 a, Vec3 b) {
        double mx = (a.xCoord + b.xCoord) * 0.5;
        double mz = (a.zCoord + b.zCoord) * 0.5;
        // Pure height interpolation — avoids snapping mid-segment to the wrong floor/roof.
        double my = (a.yCoord + b.yCoord) * 0.5;
        return new Vec3(mx, my, mz);
    }
}
