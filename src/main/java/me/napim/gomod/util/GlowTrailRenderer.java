package me.napim.gomod.util;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Vec3;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

import java.util.*;

/**
 * Renders a fading line trail on the ground behind glowing players.
 *
 * Static chest routes: line strip on block tops (depth), multiple colors/paths.
 */
public class GlowTrailRenderer {

    private static long TRAIL_LIFETIME_MS = 7_000;
    private static final double HALF_WIDTH = 0.075;
    private static final double MIN_DIST_SQ = 0.07 * 0.07;
    /** If the player jumps farther than this between samples, treat as teleport — no trail segment. */
    private static final double TELEPORT_BREAK_DIST_SQ = 16.0 * 16.0;
    private static final int MAX_POINTS_PER_PLAYER = 1200;
    private static final float MAX_ALPHA = 0.70f;
    private static final double Y_OFFSET = 0.018;

    private static final Map<String, Deque<TrailPoint>> playerTrails = new LinkedHashMap<>();
    private static final Map<String, double[]> lastPositions = new HashMap<>();

    /** Multiple named chest-route polylines (world space, already smoothed). */
    private static final List<StaticChestRoute> staticChestRoutes = new ArrayList<>();

    /** Fewer vertices along straightaways while preserving rounded corner curves (CPU + GPU). */
    private static final double CHEST_RESAMPLE_STEP = 0.78;
    private static final double PULSE_SPEED_BPS = 0.42;
    private static final double PULSE_WIDTH = 2.8;
    private static final double PULSE_INV_WIDTH = 1.0 / PULSE_WIDTH;
    private static final double PULSE_CUTOFF = PULSE_WIDTH * 2.6;
    private static final float LINE_ALPHA_BASE = 0.84f;
    private static final double RIBBON_CORE_MIN_HALF_W = 0.036;
    private static final double RIBBON_CORE_MAX_HALF_W = 0.085;
    private static final double RIBBON_CORE_DIST_FACTOR = 0.0036;
    private static final double RIBBON_OUTER_MULT = 1.65;
    /** Extra lift after snap (snap already adds 3/16); keep minimal z-fight fix only. */
    private static final double PATH_Y_BIAS = 0.002;

    public static final class RouteSpec {
        public final String pathId;
        public final int colorRgb;
        public final List<Vec3> worldPoints;
        /**
         * When &gt;= 0, all trail points use this spawn time so repeated updates (e.g. CE drag) do not
         * reset the pulse animation every frame.
         */
        public final long stableSpawnTimeMs;

        public RouteSpec(String pathId, int colorRgb, List<Vec3> worldPoints) {
            this(pathId, colorRgb, worldPoints, -1L);
        }

        public RouteSpec(String pathId, int colorRgb, List<Vec3> worldPoints, long stableSpawnTimeMs) {
            this.pathId = pathId;
            this.colorRgb = colorRgb;
            this.worldPoints = worldPoints;
            this.stableSpawnTimeMs = stableSpawnTimeMs;
        }
    }

    private static final class TrailPoint {
        final double x, y, z;
        final long spawnTime;
        final int colorRgb;
        final float red, green, blue;
        double joinX, joinZ;
        boolean joinReady;

        TrailPoint(double x, double y, double z, long t, int c) {
            this.x = x;
            this.y = y;
            this.z = z;
            spawnTime = t;
            colorRgb = c;
            red = ((c >> 16) & 0xFF) / 255.0f;
            green = ((c >> 8) & 0xFF) / 255.0f;
            blue = (c & 0xFF) / 255.0f;
        }
    }

    private static final class StaticChestRoute {
        final String id;
        final double[] xs;
        final double[] ys;
        final double[] zs;
        final double[] tx;
        final double[] ty;
        final double[] tz;
        final double[] miterScale;
        final double[] cumDist;
        final double totalLength;
        final int count;
        final int colorRgb;
        final float red;
        final float green;
        final float blue;

        StaticChestRoute(String id, List<TrailPoint> polyline, int colorRgb) {
            this.id = id;
            this.colorRgb = colorRgb;
            this.red = ((colorRgb >> 16) & 0xFF) / 255.0f;
            this.green = ((colorRgb >> 8) & 0xFF) / 255.0f;
            this.blue = (colorRgb & 0xFF) / 255.0f;
            int n = polyline.size();
            this.count = n;
            this.xs = new double[n];
            this.ys = new double[n];
            this.zs = new double[n];
            this.tx = new double[n];
            this.ty = new double[n];
            this.tz = new double[n];
            this.miterScale = new double[n];
            this.cumDist = new double[n];
            double total = 0.0;
            for (int i = 0; i < n; i++) {
                TrailPoint p = polyline.get(i);
                this.xs[i] = p.x;
                this.ys[i] = p.y;
                this.zs[i] = p.z;
                if (i > 0) {
                    double dx = p.x - this.xs[i - 1];
                    double dy = p.y - this.ys[i - 1];
                    double dz = p.z - this.zs[i - 1];
                    total += Math.sqrt(dx * dx + dy * dy + dz * dz);
                }
                this.cumDist[i] = total;
            }
            this.totalLength = Math.max(total, 1e-5);
            computeTangentsAndMiters(this.xs, this.ys, this.zs, this.tx, this.ty, this.tz, this.miterScale);
        }
    }

    /**
     * Precomputes unit 3D bisector tangents and clamped miter scales for seamless billboard ribbons.
     * Package-private for unit testing without Minecraft classes.
     */
    static void computeTangentsAndMiters(double[] xs, double[] ys, double[] zs,
                                         double[] tx, double[] ty, double[] tz,
                                         double[] miterScale) {
        int n = xs.length;
        if (n == 0) {
            return;
        }
        if (n == 1) {
            tx[0] = 1.0;
            ty[0] = 0.0;
            tz[0] = 0.0;
            miterScale[0] = 1.0;
            return;
        }
        for (int i = 0; i < n; i++) {
            double inDx = 0.0, inDy = 0.0, inDz = 0.0;
            boolean hasIn = false;
            if (i > 0) {
                double dx = xs[i] - xs[i - 1];
                double dy = ys[i] - ys[i - 1];
                double dz = zs[i] - zs[i - 1];
                double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len > 1e-7) {
                    inDx = dx / len;
                    inDy = dy / len;
                    inDz = dz / len;
                    hasIn = true;
                }
            }
            double outDx = 0.0, outDy = 0.0, outDz = 0.0;
            boolean hasOut = false;
            if (i < n - 1) {
                double dx = xs[i + 1] - xs[i];
                double dy = ys[i + 1] - ys[i];
                double dz = zs[i + 1] - zs[i];
                double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len > 1e-7) {
                    outDx = dx / len;
                    outDy = dy / len;
                    outDz = dz / len;
                    hasOut = true;
                }
            }

            double bx, by, bz;
            if (hasIn && hasOut) {
                bx = inDx + outDx;
                by = inDy + outDy;
                bz = inDz + outDz;
                double bLen = Math.sqrt(bx * bx + by * by + bz * bz);
                if (bLen > 1e-5) {
                    bx /= bLen;
                    by /= bLen;
                    bz /= bLen;
                    double dot = bx * outDx + by * outDy + bz * outDz;
                    if (dot > 0.05) {
                        miterScale[i] = Math.min(1.45, 1.0 / Math.max(0.55, dot));
                    } else {
                        miterScale[i] = 1.0;
                    }
                } else {
                    // Near-180 degree reversal: keep a stable tangent and unit miter width.
                    bx = outDx;
                    by = outDy;
                    bz = outDz;
                    miterScale[i] = 1.0;
                }
            } else if (hasOut) {
                bx = outDx;
                by = outDy;
                bz = outDz;
                miterScale[i] = 1.0;
            } else if (hasIn) {
                bx = inDx;
                by = inDy;
                bz = inDz;
                miterScale[i] = 1.0;
            } else {
                bx = 1.0;
                by = 0.0;
                bz = 0.0;
                miterScale[i] = 1.0;
            }
            tx[i] = bx;
            ty[i] = by;
            tz[i] = bz;
        }
    }

    public static void setLifetimeSeconds(int seconds) {
        TRAIL_LIFETIME_MS = Math.max(1, Math.min(120, seconds)) * 1000L;
    }

    public static int getLifetimeSeconds() {
        return (int) (TRAIL_LIFETIME_MS / 1000L);
    }

    public static void recordPosition(String playerName, double x, double y, double z, int colorRgb) {
        if (playerName == null) {
            return;
        }
        playerName = playerName.trim().toLowerCase(java.util.Locale.ROOT);
        double[] last = lastPositions.get(playerName);
        if (last != null) {
            double dx = x - last[0], dy = y - last[1], dz = z - last[2];
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq < MIN_DIST_SQ) {
                return;
            }
            if (distSq > TELEPORT_BREAK_DIST_SQ) {
                Deque<TrailPoint> t = playerTrails.get(playerName);
                if (t != null) {
                    t.clear();
                }
                last[0] = x;
                last[1] = y;
                last[2] = z;
                return;
            }
        }
        if (last == null) {
            lastPositions.put(playerName, new double[]{x, y, z});
        } else {
            last[0] = x;
            last[1] = y;
            last[2] = z;
        }
        Deque<TrailPoint> trail = playerTrails.get(playerName);
        if (trail == null) {
            trail = new ArrayDeque<>();
            playerTrails.put(playerName, trail);
        }
        trail.addLast(new TrailPoint(x, y, z, System.currentTimeMillis(), colorRgb));
        while (trail.size() > MAX_POINTS_PER_PLAYER) {
            trail.removeFirst();
        }
    }

    public static boolean hasTrailPoints() {
        if (!staticChestRoutes.isEmpty()) {
            for (StaticChestRoute r : staticChestRoutes) {
                if (r.count >= 2) {
                    return true;
                }
            }
        }
        for (Deque<TrailPoint> d : playerTrails.values()) {
            if (d.size() >= 2) {
                return true;
            }
        }
        return false;
    }

    public static void clear() {
        playerTrails.clear();
        lastPositions.clear();
    }

    /**
     * Stops drawing the glow trail for one player immediately (used when /glowplayer or /glowplayer2
     * removes them — otherwise {@link #cleanupAndRender} keeps rendering until the trail expires.
     */
    public static void removeTrailForPlayer(String playerName) {
        if (playerName == null || playerName.isEmpty()) {
            return;
        }
        String key = playerName.trim().toLowerCase(java.util.Locale.ROOT);
        playerTrails.remove(key);
        lastPositions.remove(key);
    }

    /** Replaces every static chest route (multiple paths / colors). */
    public static void setStaticChestRoutes(List<RouteSpec> routes) {
        staticChestRoutes.clear();
        if (routes == null) {
            return;
        }
        long tDefault = System.currentTimeMillis();
        for (RouteSpec spec : routes) {
            if (spec == null || spec.worldPoints == null || spec.worldPoints.size() < 2) {
                continue;
            }
            long t = spec.stableSpawnTimeMs >= 0L ? spec.stableSpawnTimeMs : tDefault;
            String id = spec.pathId != null ? spec.pathId : "route";
            List<TrailPoint> keyPts = new ArrayList<>();
            for (Vec3 v : spec.worldPoints) {
                if (v == null) {
                    continue;
                }
                keyPts.add(new TrailPoint(v.xCoord, v.yCoord, v.zCoord, t, spec.colorRgb));
            }
            if (keyPts.size() < 2) {
                continue;
            }
            // Resample once when the route is set — not every render frame.
            List<TrailPoint> dense = resamplePolyline3d(keyPts.toArray(new TrailPoint[0]), CHEST_RESAMPLE_STEP, t);
            if (dense.size() >= 2) {
                staticChestRoutes.add(new StaticChestRoute(id, dense, spec.colorRgb));
            }
        }
    }

    /** @deprecated use {@link #setStaticChestRoutes(List)} */
    @Deprecated
    public static void setStaticChestRouteFromVec3(List<Vec3> worldPoints, int colorRgb) {
        List<RouteSpec> one = new ArrayList<>();
        one.add(new RouteSpec("main", colorRgb, worldPoints));
        setStaticChestRoutes(one);
    }

    public static void clearStaticChestRoute() {
        staticChestRoutes.clear();
    }

    public static boolean hasStaticChestRoute() {
        for (StaticChestRoute r : staticChestRoutes) {
            if (r.count >= 2) {
                return true;
            }
        }
        return false;
    }

    /** Uniform arc-length resample in 3D — no ground snap (stays under bridges). */
    private static List<TrailPoint> resamplePolyline3d(TrailPoint[] src, double step, long t) {
        List<TrailPoint> out = new ArrayList<>();
        if (src.length < 2) {
            return out;
        }
        int color = src[0].colorRgb;
        for (int i = 0; i < src.length - 1; i++) {
            TrailPoint a = src[i];
            TrailPoint b = src[i + 1];
            double dx = b.x - a.x;
            double dy = b.y - a.y;
            double dz = b.z - a.z;
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            int nSteps = Math.max(1, (int) Math.ceil(len / step));
            for (int s = 0; s <= nSteps; s++) {
                if (i > 0 && s == 0) {
                    continue;
                }
                double f = s / (double) nSteps;
                double x = a.x + dx * f;
                double y = a.y + dy * f;
                double z = a.z + dz * f;
                out.add(new TrailPoint(x, y, z, t, color));
            }
        }
        return out;
    }

    /**
     * Renders a seamless feathered billboard ribbon along the route with shared mitered vertices
     * (zero per-frame heap allocations, zero miter slits between segments).
     */
    private static void renderChestRibbon(WorldRenderer wr, StaticChestRoute route,
                                          double camX, double camY, double camZ, long now) {
        int n = route.count;
        if (n < 2) {
            return;
        }
        double total = route.totalLength;
        double pulseHead = (now * 0.001) * PULSE_SPEED_BPS % total;
        float baseR = route.red;
        float baseG = route.green;
        float baseB = route.blue;
        double[] xs = route.xs;
        double[] ys = route.ys;
        double[] zs = route.zs;
        double[] txs = route.tx;
        double[] tys = route.ty;
        double[] tzs = route.tz;
        double[] miters = route.miterScale;
        double[] cum = route.cumDist;

        double prevSx = 0.0, prevSy = 0.0, prevSz = 0.0;
        double prevTx = 0.0, prevTy = 0.0, prevTz = 0.0;
        double prevOLx = 0.0, prevOLy = 0.0, prevOLz = 0.0;
        double prevILx = 0.0, prevILy = 0.0, prevILz = 0.0;
        double prevIRx = 0.0, prevIRy = 0.0, prevIRz = 0.0;
        double prevORx = 0.0, prevORy = 0.0, prevORz = 0.0;
        float prevR = baseR, prevG = baseG, prevB = baseB, prevA = LINE_ALPHA_BASE;

        for (int i = 0; i < n; i++) {
            double vx = xs[i] - camX;
            double vy = ys[i] - camY + PATH_Y_BIAS;
            double vz = zs[i] - camZ;
            double tx = txs[i];
            double ty = tys[i];
            double tz = tzs[i];

            // Screen-aligned perpendicular side vector S = normalize(V x T).
            double sx = vy * tz - vz * ty;
            double sy = vz * tx - vx * tz;
            double sz = vx * ty - vy * tx;
            double sLenSq = sx * sx + sy * sy + sz * sz;
            if (sLenSq < 1e-8) {
                // Fallback when view vector aligns with tangent: cross (0, 1, 0) x T.
                sx = tz;
                sy = 0.0;
                sz = -tx;
                sLenSq = sx * sx + sz * sz;
                if (sLenSq < 1e-8) {
                    sx = 1.0;
                    sy = 0.0;
                    sz = 0.0;
                    sLenSq = 1.0;
                }
            }
            double invS = 1.0 / Math.sqrt(sLenSq);
            sx *= invS;
            sy *= invS;
            sz *= invS;

            if (i > 0) {
                double tDot = tx * prevTx + ty * prevTy + tz * prevTz;
                if (tDot > 0.0 && (sx * prevSx + sy * prevSy + sz * prevSz) < 0.0) {
                    sx = -sx;
                    sy = -sy;
                    sz = -sz;
                }
            }

            double dist = Math.sqrt(vx * vx + vy * vy + vz * vz);
            double coreHalf = dist * RIBBON_CORE_DIST_FACTOR;
            if (coreHalf < RIBBON_CORE_MIN_HALF_W) {
                coreHalf = RIBBON_CORE_MIN_HALF_W;
            } else if (coreHalf > RIBBON_CORE_MAX_HALF_W) {
                coreHalf = RIBBON_CORE_MAX_HALF_W;
            }
            coreHalf *= miters[i];
            double outerHalf = coreHalf * RIBBON_OUTER_MULT;

            float r = baseR;
            float g = baseG;
            float b = baseB;
            float a = LINE_ALPHA_BASE;
            double d = cum[i] - pulseHead;
            if (d > -PULSE_CUTOFF && d < PULSE_CUTOFF) {
                double u = d * PULSE_INV_WIDTH;
                float pulse = (float) Math.exp(-(u * u));
                a = Math.min(0.98f, LINE_ALPHA_BASE + 0.14f * pulse);
                float lift = 0.35f * pulse;
                r = baseR + (1.0f - baseR) * lift;
                g = baseG + (1.0f - baseG) * lift;
                b = baseB + (1.0f - baseB) * lift;
            }

            double olx = vx - sx * outerHalf, oly = vy - sy * outerHalf, olz = vz - sz * outerHalf;
            double ilx = vx - sx * coreHalf,  ily = vy - sy * coreHalf,  ilz = vz - sz * coreHalf;
            double irx = vx + sx * coreHalf,  iry = vy + sy * coreHalf,  irz = vz + sz * coreHalf;
            double orx = vx + sx * outerHalf, ory = vy + sy * outerHalf, orz = vz + sz * outerHalf;

            if (i > 0) {
                // 1. Left anti-aliased feather edge
                wr.pos(prevOLx, prevOLy, prevOLz).color(prevR, prevG, prevB, 0.0f).endVertex();
                wr.pos(prevILx, prevILy, prevILz).color(prevR, prevG, prevB, prevA).endVertex();
                wr.pos(ilx, ily, ilz).color(r, g, b, a).endVertex();
                wr.pos(olx, oly, olz).color(r, g, b, 0.0f).endVertex();

                // 2. Solid core strip
                wr.pos(prevILx, prevILy, prevILz).color(prevR, prevG, prevB, prevA).endVertex();
                wr.pos(prevIRx, prevIRy, prevIRz).color(prevR, prevG, prevB, prevA).endVertex();
                wr.pos(irx, iry, irz).color(r, g, b, a).endVertex();
                wr.pos(ilx, ily, ilz).color(r, g, b, a).endVertex();

                // 3. Right anti-aliased feather edge
                wr.pos(prevIRx, prevIRy, prevIRz).color(prevR, prevG, prevB, prevA).endVertex();
                wr.pos(prevORx, prevORy, prevORz).color(prevR, prevG, prevB, 0.0f).endVertex();
                wr.pos(orx, ory, orz).color(r, g, b, 0.0f).endVertex();
                wr.pos(irx, iry, irz).color(r, g, b, a).endVertex();
            }

            prevSx = sx; prevSy = sy; prevSz = sz;
            prevTx = tx; prevTy = ty; prevTz = tz;
            prevOLx = olx; prevOLy = oly; prevOLz = olz;
            prevILx = ilx; prevILy = ily; prevILz = ilz;
            prevIRx = irx; prevIRy = iry; prevIRz = irz;
            prevORx = orx; prevORy = ory; prevORz = orz;
            prevR = r; prevG = g; prevB = b; prevA = a;
        }
    }

    public static void cleanupAndRender(float partialTicks) {
        if (GomodChestWorldOverlayFrame.isTrailAlreadyDrawnThisFrame()) {
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Deque<TrailPoint>>> it = playerTrails.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Deque<TrailPoint>> entry = it.next();
            Deque<TrailPoint> trail = entry.getValue();
            while (!trail.isEmpty() && now - trail.peekFirst().spawnTime > TRAIL_LIFETIME_MS) {
                trail.removeFirst();
            }
            // Keep 1-point trails across frames so the next movement can form a segment.
            // Old logic removed entries whenever size < 2, which wiped the first sample
            // every frame after recordPosition → /glowplayer never showed a trail.
            if (trail.isEmpty()) {
                it.remove();
                lastPositions.remove(entry.getKey());
            }
        }

        if (!hasTrailPoints()) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.getRenderViewEntity() == null) {
            return;
        }

        net.minecraft.entity.Entity cam = mc.getRenderViewEntity();
        double camX = cam.lastTickPosX + (cam.posX - cam.lastTickPosX) * partialTicks;
        double camY = cam.lastTickPosY + (cam.posY - cam.lastTickPosY) * partialTicks;
        double camZ = cam.lastTickPosZ + (cam.posZ - cam.lastTickPosZ) * partialTicks;

        GlStateManager.pushMatrix();
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.enableDepth();
        GlStateManager.enableBlend();
        GlStateManager.disableCull();
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.003f);

        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        // Additive ribbons share a draw and preserve the original quad order and fade.
        GlStateManager.depthMask(false);
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        boolean drawingTrails = false;
        for (Deque<TrailPoint> trail : playerTrails.values()) {
            if (trail.size() < 2) {
                continue;
            }
            if (!drawingTrails) {
                wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
                drawingTrails = true;
            }
            drawPlayerTrail(wr, trail, camX, camY, camZ, now);
        }
        if (drawingTrails) {
            tess.draw();
        }

        if (hasStaticChestRoute()) {
            GlStateManager.depthMask(false);
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager.shadeModel(GL11.GL_SMOOTH);
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            for (StaticChestRoute route : staticChestRoutes) {
                renderChestRibbon(wr, route, camX, camY, camZ, now);
            }
            tess.draw();
            GlStateManager.shadeModel(GL11.GL_FLAT);
        }

        GlStateManager.enableCull();
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture2D();
        GlStateManager.enableLighting();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.disableBlend();
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
        GlStateManager.popMatrix();
        GomodChestWorldOverlayFrame.markTrailDrawnThisFrame();
    }
    private static void drawPlayerTrail(WorldRenderer wr, Deque<TrailPoint> trail,
                                        double camX, double camY, double camZ, long now) {
        Iterator<TrailPoint> points = trail.iterator();
        TrailPoint a = points.next();
        TrailPoint b = points.next();
        updateJoin(null, a, b);
        float alphaA = trailAlpha(a, now);
        while (true) {
            TrailPoint next = points.hasNext() ? points.next() : null;
            updateJoin(a, b, next);
            float alphaB = trailAlpha(b, now);
            if (alphaA >= 0.003f || alphaB >= 0.003f) {
                double ax = a.x - camX, ay = a.y - camY + Y_OFFSET, az = a.z - camZ;
                double bx = b.x - camX, by = b.y - camY + Y_OFFSET, bz = b.z - camZ;
                wr.pos(ax - a.joinX, ay, az - a.joinZ).color(a.red, a.green, a.blue, alphaA).endVertex();
                wr.pos(ax + a.joinX, ay, az + a.joinZ).color(a.red, a.green, a.blue, alphaA).endVertex();
                wr.pos(bx + b.joinX, by, bz + b.joinZ).color(b.red, b.green, b.blue, alphaB).endVertex();
                wr.pos(bx - b.joinX, by, bz - b.joinZ).color(b.red, b.green, b.blue, alphaB).endVertex();
            }
            if (next == null) {
                break;
            }
            a = b;
            b = next;
            alphaA = alphaB;
        }
    }

    private static float trailAlpha(TrailPoint point, long now) {
        return (1.0f - Math.min(1.0f, (float) (now - point.spawnTime) / TRAIL_LIFETIME_MS)) * MAX_ALPHA;
    }

    private static void updateJoin(TrailPoint previous, TrailPoint current, TrailPoint next) {
        boolean interior = previous != null && next != null;
        // Interior neighbours are stable until the point becomes the head of the deque.
        if (interior && current.joinReady) {
            return;
        }
        current.joinReady = interior;
        double dx1 = previous != null ? current.x - previous.x : 0.0;
        double dz1 = previous != null ? current.z - previous.z : 0.0;
        double dx2 = next != null ? next.x - current.x : 0.0;
        double dz2 = next != null ? next.z - current.z : 0.0;
        double len1 = Math.sqrt(dx1 * dx1 + dz1 * dz1);
        double len2 = Math.sqrt(dx2 * dx2 + dz2 * dz2);
        if (len1 < 1e-6 || len2 < 1e-6) {
            double length = len1 >= 1e-6 ? len1 : len2;
            if (length < 1e-6) {
                current.joinX = HALF_WIDTH;
                current.joinZ = 0.0;
            } else {
                current.joinX = -(len1 >= 1e-6 ? dz1 : dz2) / length * HALF_WIDTH;
                current.joinZ = (len1 >= 1e-6 ? dx1 : dx2) / length * HALF_WIDTH;
            }
            return;
        }
        double p1x = -dz1 / len1, p1z = dx1 / len1;
        double mx = p1x - dz2 / len2, mz = p1z + dx2 / len2;
        double length = Math.sqrt(mx * mx + mz * mz);
        if (length < 0.01) {
            current.joinX = p1x * HALF_WIDTH;
            current.joinZ = p1z * HALF_WIDTH;
            return;
        }
        mx /= length;
        mz /= length;
        double dot = mx * p1x + mz * p1z;
        double limit = HALF_WIDTH * 4.0;
        double scale = Math.abs(dot) > 0.07 ? HALF_WIDTH / dot : limit * Math.signum(dot);
        scale = Math.max(-limit, Math.min(limit, scale));
        current.joinX = mx * scale;
        current.joinZ = mz * scale;
    }

}
