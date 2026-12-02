package me.napim.gomod.features;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.napim.gomod.Main;
import me.napim.gomod.util.GameContext;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lifts supported Blitz pregame lobbies visually into the live game map while
 * keeping real collisions, players, and server state untouched in the original room.
 */
public final class BlitzPregameView {

    public enum EditMode {
        OFF,
        HIDE,
        BARRIER
    }

    public static final class BlockCoord {
        public final int x;
        public final int y;
        public final int z;

        public BlockCoord(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public static BlockCoord of(BlockPos pos) {
            return new BlockCoord(pos.getX(), pos.getY(), pos.getZ());
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BlockCoord)) return false;
            BlockCoord that = (BlockCoord) o;
            return x == that.x && y == that.y && z == that.z;
        }

        @Override
        public int hashCode() {
            int result = x;
            result = 31 * result + y;
            result = 31 * result + z;
            return result;
        }

        @Override
        public String toString() {
            return x + " " + y + " " + z;
        }
    }

    public static final class BlockEditAction {
        public enum Kind {
            NONE,
            HIDDEN,
            BARRIER
        }

        public final String mapKey;
        public final BlockCoord pos;
        public final Kind previousKind;
        public final Kind newKind;

        public BlockEditAction(String mapKey, BlockCoord pos, Kind previousKind, Kind newKind) {
            this.mapKey = mapKey;
            this.pos = pos;
            this.previousKind = previousKind;
            this.newKind = newKind;
        }
    }

    public static final class MapPreset {
        public String mapName;
        public int anchorX;
        public int anchorY;
        public int anchorZ;
        public int offsetX;
        public int offsetY;
        public int offsetZ;
        public int minX;
        public int minY;
        public int minZ;
        public int maxX;
        public int maxY;
        public int maxZ;
        public final Set<BlockCoord> hiddenBlocks = new LinkedHashSet<BlockCoord>();
        public final Set<BlockCoord> barrierBlocks = new LinkedHashSet<BlockCoord>();

        public MapPreset(
                String mapName,
                int anchorX, int anchorY, int anchorZ,
                int offsetX, int offsetY, int offsetZ,
                int minX, int minY, int minZ,
                int maxX, int maxY, int maxZ) {
            this.mapName = mapName;
            this.anchorX = anchorX;
            this.anchorY = anchorY;
            this.anchorZ = anchorZ;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.offsetZ = offsetZ;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
            normalizeBounds();
        }

        public void normalizeBounds() {
            if (minX > maxX) {
                int t = minX; minX = maxX; maxX = t;
            }
            if (minY > maxY) {
                int t = minY; minY = maxY; maxY = t;
            }
            if (minZ > maxZ) {
                int t = minZ; minZ = maxZ; maxZ = t;
            }
        }

        public void setBounds(int x1, int y1, int z1, int x2, int y2, int z2) {
            this.minX = x1;
            this.minY = y1;
            this.minZ = z1;
            this.maxX = x2;
            this.maxY = y2;
            this.maxZ = z2;
            normalizeBounds();
        }

        public void setAnchor(int x, int y, int z) {
            this.anchorX = x;
            this.anchorY = y;
            this.anchorZ = z;
        }

        public void setTarget(int x, int y, int z) {
            this.offsetX = x - this.anchorX;
            this.offsetY = y - this.anchorY;
            this.offsetZ = z - this.anchorZ;
        }

        public void nudge(int dx, int dy, int dz) {
            this.offsetX += dx;
            this.offsetY += dy;
            this.offsetZ += dz;
        }

        public int getTargetX() {
            return anchorX + offsetX;
        }

        public int getTargetY() {
            return anchorY + offsetY;
        }

        public int getTargetZ() {
            return anchorZ + offsetZ;
        }

        public boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX
                    && y >= minY && y <= maxY
                    && z >= minZ && z <= maxZ;
        }

        public boolean contains(BlockPos pos) {
            if (pos == null) return false;
            return contains(pos.getX(), pos.getY(), pos.getZ());
        }

        public boolean containsEntity(double x, double y, double z, double margin) {
            return x >= minX - margin && x <= maxX + 1.0 + margin
                    && y >= minY - margin && y <= maxY + 2.0 + margin
                    && z >= minZ - margin && z <= maxZ + 1.0 + margin;
        }

        public BlockEditAction.Kind getEditKind(int x, int y, int z) {
            return getEditKind(new BlockCoord(x, y, z));
        }

        public BlockEditAction.Kind getEditKind(BlockCoord pos) {
            if (hiddenBlocks.contains(pos)) return BlockEditAction.Kind.HIDDEN;
            if (barrierBlocks.contains(pos)) return BlockEditAction.Kind.BARRIER;
            return BlockEditAction.Kind.NONE;
        }

        public BlockEditAction.Kind getEditKindPos(BlockPos pos) {
            if (pos == null) return BlockEditAction.Kind.NONE;
            return getEditKind(pos.getX(), pos.getY(), pos.getZ());
        }

        public void setEditKind(BlockCoord pos, BlockEditAction.Kind kind) {
            hiddenBlocks.remove(pos);
            barrierBlocks.remove(pos);
            if (kind == BlockEditAction.Kind.HIDDEN) {
                hiddenBlocks.add(pos);
            } else if (kind == BlockEditAction.Kind.BARRIER) {
                barrierBlocks.add(pos);
            }
        }

        public boolean isBlockEdited(BlockPos pos) {
            return pos != null && isBlockEdited(pos.getX(), pos.getY(), pos.getZ());
        }

        public boolean isBlockEdited(int x, int y, int z) {
            BlockCoord coord = new BlockCoord(x, y, z);
            return hiddenBlocks.contains(coord) || barrierBlocks.contains(coord);
        }

        public MapPreset copy() {
            MapPreset copy = new MapPreset(
                    mapName, anchorX, anchorY, anchorZ,
                    offsetX, offsetY, offsetZ,
                    minX, minY, minZ, maxX, maxY, maxZ);
            copy.hiddenBlocks.addAll(hiddenBlocks);
            copy.barrierBlocks.addAll(barrierBlocks);
            return copy;
        }
    }

    private static final String PRESETS_FILE_NAME = "pregame_view_presets.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final double EDIT_REACH = 8.0;
    private static final double EDIT_STEP = 0.05;
    private static final double NEAREST_PRESET_MAX_DIST_SQ = 64.0 * 64.0;

    private static final Map<String, MapPreset> PRESETS = new LinkedHashMap<String, MapPreset>();
    private static final Deque<BlockEditAction> UNDO_STACK = new ArrayDeque<BlockEditAction>();
    private static boolean presetsLoaded = false;

    private static volatile boolean debugForceActive = false;
    private static volatile String debugMapName = null;
    private static volatile EditMode editMode = EditMode.OFF;

    private static volatile boolean renderShiftActive = false;
    private static volatile MapPreset activeRenderPreset = null;
    private static volatile World lastWorld = null;
    private static volatile boolean lastSuppressedBarrier = false;
    private static volatile BlockPos pendingPos1 = null;
    private static volatile long lastOutOfBoundsWarnMs = 0L;
    private static volatile File presetsFileOverrideForTests = null;

    private BlitzPregameView() {
    }

    public static MapPreset createDefaultPreset(String mapName) {
        String key = normalizeKey(mapName);
        if ("caelumv2".equals(key)) {
            return new MapPreset(
                    "Caelum v2",
                    -2467, 97, 790,
                    2, 48, 0,
                    -2483, 93, 774,
                    -2451, 113, 806);
        }
        if ("peaks".equals(key)) {
            return new MapPreset(
                    "Peaks",
                    -2544, 110, 759,
                    106, -64, 0,
                    -2560, 106, 743,
                    -2528, 126, 775);
        }
        return null;
    }

    public static String normalizeKey(String mapName) {
        if (mapName == null) return "";
        return mapName.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s_-]+", "");
    }

    public static synchronized void ensureLoaded() {
        if (presetsLoaded) return;
        presetsLoaded = true;
        registerBuiltInDefaults();
        loadPresetsFromFile(getPresetsFile());
    }

    private static void registerBuiltInDefaults() {
        PRESETS.put("caelumv2", createDefaultPreset("Caelum v2"));
        PRESETS.put("peaks", createDefaultPreset("Peaks"));
    }

    public static File getPresetsFile() {
        if (presetsFileOverrideForTests != null) {
            return presetsFileOverrideForTests;
        }
        return new File(ConfigManager.getGomodDataDirectory(), PRESETS_FILE_NAME);
    }

    public static synchronized void setPresetsFileOverrideForTests(File file) {
        presetsFileOverrideForTests = file;
    }

    public static synchronized Map<String, MapPreset> getPresetsSnapshot() {
        ensureLoaded();
        Map<String, MapPreset> snapshot = new LinkedHashMap<String, MapPreset>();
        for (Map.Entry<String, MapPreset> entry : PRESETS.entrySet()) {
            snapshot.put(entry.getKey(), entry.getValue().copy());
        }
        return Collections.unmodifiableMap(snapshot);
    }

    public static synchronized MapPreset getPreset(String mapName) {
        ensureLoaded();
        if (mapName == null) return null;
        return PRESETS.get(normalizeKey(mapName));
    }

    public static synchronized MapPreset getOrCreatePreset(String mapName, int defaultX, int defaultY, int defaultZ) {
        ensureLoaded();
        String cleanName = (mapName == null || mapName.trim().isEmpty()) ? "Caelum v2" : mapName.trim();
        String key = normalizeKey(cleanName);
        MapPreset existing = PRESETS.get(key);
        if (existing != null) {
            return existing;
        }
        MapPreset def = createDefaultPreset(cleanName);
        if (def != null) {
            PRESETS.put(key, def);
            return def;
        }
        MapPreset created = new MapPreset(
                cleanName,
                defaultX, defaultY, defaultZ,
                0, 40, 0,
                defaultX - 16, defaultY - 4, defaultZ - 16,
                defaultX + 16, defaultY + 16, defaultZ + 16);
        PRESETS.put(key, created);
        return created;
    }

    public static synchronized void resetForTests() {
        PRESETS.clear();
        UNDO_STACK.clear();
        presetsLoaded = true;
        registerBuiltInDefaults();
        debugForceActive = false;
        debugMapName = null;
        editMode = EditMode.OFF;
        renderShiftActive = false;
        activeRenderPreset = null;
        pendingPos1 = null;
    }

    public static synchronized void loadPresetsFromFile(File file) {
        if (file == null || !file.exists()) return;
        FileReader reader = null;
        try {
            reader = new FileReader(file);
            JsonElement parsed = new JsonParser().parse(reader);
            if (parsed == null || !parsed.isJsonObject()) return;
            JsonObject root = parsed.getAsJsonObject();
            JsonObject mapsObj = root.has("maps") && root.get("maps").isJsonObject()
                    ? root.getAsJsonObject("maps") : root;
            for (Map.Entry<String, JsonElement> entry : mapsObj.entrySet()) {
                if (!entry.getValue().isJsonObject()) continue;
                MapPreset preset = parsePresetJson(entry.getKey(), entry.getValue().getAsJsonObject());
                if (preset != null) {
                    PRESETS.put(normalizeKey(preset.mapName), preset);
                }
            }
        } catch (Throwable t) {
            System.err.println("[BlitzPregameView] Failed to load presets: " + t.getMessage());
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    public static synchronized void savePresets() {
        ensureLoaded();
        savePresetsToFile(getPresetsFile());
    }

    public static synchronized void savePresetsToFile(File file) {
        if (file == null) return;
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        JsonObject root = new JsonObject();
        JsonObject mapsObj = new JsonObject();
        for (MapPreset preset : PRESETS.values()) {
            mapsObj.add(preset.mapName, toJsonObject(preset));
        }
        root.add("maps", mapsObj);

        FileWriter writer = null;
        try {
            writer = new FileWriter(file);
            GSON.toJson(root, writer);
        } catch (Throwable t) {
            System.err.println("[BlitzPregameView] Failed to save presets: " + t.getMessage());
        } finally {
            if (writer != null) {
                try {
                    writer.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static MapPreset parsePresetJson(String fallbackName, JsonObject obj) {
        String name = obj.has("mapName") ? obj.get("mapName").getAsString() : fallbackName;
        if (name == null || name.trim().isEmpty()) return null;

        int ax = getInt(obj, "anchorX", 0);
        int ay = getInt(obj, "anchorY", 64);
        int az = getInt(obj, "anchorZ", 0);
        int ox = getInt(obj, "offsetX", 0);
        int oy = getInt(obj, "offsetY", 0);
        int oz = getInt(obj, "offsetZ", 0);
        int minX = getInt(obj, "minX", ax - 16);
        int minY = getInt(obj, "minY", ay - 4);
        int minZ = getInt(obj, "minZ", az - 16);
        int maxX = getInt(obj, "maxX", ax + 16);
        int maxY = getInt(obj, "maxY", ay + 16);
        int maxZ = getInt(obj, "maxZ", az + 16);

        MapPreset preset = new MapPreset(name, ax, ay, az, ox, oy, oz, minX, minY, minZ, maxX, maxY, maxZ);
        readBlockPosList(obj, "hiddenBlocks", preset.hiddenBlocks);
        readBlockPosList(obj, "barrierBlocks", preset.barrierBlocks);
        return preset;
    }

    private static void readBlockPosList(JsonObject obj, String key, Set<BlockCoord> out) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) return;
        JsonArray arr = obj.getAsJsonArray(key);
        for (JsonElement el : arr) {
            if (el.isJsonArray()) {
                JsonArray triple = el.getAsJsonArray();
                if (triple.size() >= 3) {
                    out.add(new BlockCoord(triple.get(0).getAsInt(), triple.get(1).getAsInt(), triple.get(2).getAsInt()));
                }
            } else if (el.isJsonPrimitive()) {
                String[] parts = el.getAsString().split(",");
                if (parts.length == 3) {
                    try {
                        out.add(new BlockCoord(
                                Integer.parseInt(parts[0].trim()),
                                Integer.parseInt(parts[1].trim()),
                                Integer.parseInt(parts[2].trim())));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
    }

    public static JsonObject toJsonObject(MapPreset preset) {
        JsonObject obj = new JsonObject();
        obj.addProperty("mapName", preset.mapName);
        obj.addProperty("anchorX", preset.anchorX);
        obj.addProperty("anchorY", preset.anchorY);
        obj.addProperty("anchorZ", preset.anchorZ);
        obj.addProperty("offsetX", preset.offsetX);
        obj.addProperty("offsetY", preset.offsetY);
        obj.addProperty("offsetZ", preset.offsetZ);
        obj.addProperty("minX", preset.minX);
        obj.addProperty("minY", preset.minY);
        obj.addProperty("minZ", preset.minZ);
        obj.addProperty("maxX", preset.maxX);
        obj.addProperty("maxY", preset.maxY);
        obj.addProperty("maxZ", preset.maxZ);
        obj.add("hiddenBlocks", toBlockPosArray(preset.hiddenBlocks));
        obj.add("barrierBlocks", toBlockPosArray(preset.barrierBlocks));
        return obj;
    }

    private static JsonArray toBlockPosArray(Set<BlockCoord> blocks) {
        JsonArray arr = new JsonArray();
        for (BlockCoord pos : blocks) {
            JsonArray triple = new JsonArray();
            triple.add(new com.google.gson.JsonPrimitive(pos.x));
            triple.add(new com.google.gson.JsonPrimitive(pos.y));
            triple.add(new com.google.gson.JsonPrimitive(pos.z));
            arr.add(triple);
        }
        return arr;
    }

    private static int getInt(JsonObject obj, String key, int def) {
        return obj.has(key) ? obj.get(key).getAsInt() : def;
    }

    public static void onEnabledChanged(boolean enabled) {
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (!enabled) {
                editMode = EditMode.OFF;
                renderShiftActive = false;
                activeRenderPreset = null;
                BlitzPregameViewRenderer.invalidateDisplayLists();
            } else {
                BlitzPregameViewRenderer.markMeshDirty();
            }
            if (mc != null && mc.theWorld != null) {
                BarrierVisibilityRangeTicker.requestFullBarrierRemesh();
            }
        } catch (Throwable ignored) {
        }
    }

    public static void onClientTick(Minecraft mc) {
        if (!GomodFixes.isBlitzPregameViewAvailable() || mc == null) return;
        World world = mc.theWorld;
        if (world != lastWorld) {
            lastWorld = world;
            debugForceActive = false;
            debugMapName = null;
            editMode = EditMode.OFF;
            renderShiftActive = false;
            activeRenderPreset = null;
            pendingPos1 = null;
            UNDO_STACK.clear();
            BlitzPregameViewRenderer.invalidateDisplayLists();
        }
        boolean suppressed = shouldSuppressBarrierVisibility(mc);
        if (suppressed != lastSuppressedBarrier) {
            lastSuppressedBarrier = suppressed;
            if (world != null) {
                BarrierVisibilityRangeTicker.requestFullBarrierRemesh();
            }
        }
        if (world != null && isEffectivelyActive(mc)) {
            BlitzPregameViewRenderer.tickMeshStability(mc);
        }
    }

    public static boolean isLivePregameContext(Minecraft mc) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) {
            return false;
        }
        if (ReplaySettings.isReplayActive()) {
            return false;
        }
        return GameContext.isBlitzPregameLobby(mc)
                && !GameContext.isBlitzHypixelHubQueueSidebar(mc)
                && !GameContext.isBlitzCagePhaseSidebar(mc)
                && !BarrierVisibility.isPreCageSuppressActive();
    }

    public static boolean shouldSuppressBarrierVisibility(Minecraft mc) {
        if (!GomodFixes.isBlitzPregameViewAvailable() || mc == null || mc.theWorld == null) {
            return false;
        }
        if (debugForceActive) {
            return true;
        }
        return GomodFixes.isBlitzPregameViewEnabled() && isLivePregameContext(mc);
    }

    public static boolean isEffectivelyActive(Minecraft mc) {
        if (!GomodFixes.isBlitzPregameViewAvailable() || mc == null || mc.theWorld == null || mc.thePlayer == null) {
            return false;
        }
        if (!debugForceActive && (!GomodFixes.isBlitzPregameViewEnabled() || !isLivePregameContext(mc))) {
            return false;
        }
        return resolveActivePreset(mc) != null;
    }

    public static boolean isActiveForRender(Minecraft mc) {
        return isEffectivelyActive(mc);
    }

    public static synchronized MapPreset resolveActivePreset(Minecraft mc) {
        ensureLoaded();
        if (debugForceActive && debugMapName != null) {
            MapPreset explicit = PRESETS.get(normalizeKey(debugMapName));
            if (explicit != null) return explicit;
        }
        if (mc != null && mc.theWorld != null) {
            String currentMap = MapQueuer.getCurrentMap();
            if (currentMap != null) {
                MapPreset byMap = PRESETS.get(normalizeKey(currentMap));
                if (byMap != null) return byMap;
            }
            if (mc.thePlayer != null) {
                MapPreset nearest = findNearestPreset(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
                if (nearest != null) return nearest;
            }
        }
        if (debugForceActive) {
            return PRESETS.get("caelumv2");
        }
        return null;
    }

    public static synchronized MapPreset resolveEditablePreset(Minecraft mc) {
        ensureLoaded();
        MapPreset active = resolveActivePreset(mc);
        if (active != null) return active;
        return PRESETS.get("caelumv2");
    }

    private static MapPreset findNearestPreset(double x, double y, double z) {
        MapPreset best = null;
        double bestDistSq = NEAREST_PRESET_MAX_DIST_SQ;
        for (MapPreset preset : PRESETS.values()) {
            double dx = x - preset.anchorX;
            double dy = y - preset.anchorY;
            double dz = z - preset.anchorZ;
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 <= bestDistSq) {
                bestDistSq = d2;
                best = preset;
            }
        }
        return best;
    }

    public static boolean isDebugForceActive() {
        return debugForceActive;
    }

    public static String getDebugMapName() {
        return debugMapName;
    }

    public static void setDebugForceActive(boolean active, String mapName) {
        if (!GomodFixes.isBlitzPregameViewAvailable()) return;
        ensureLoaded();
        debugForceActive = active;
        if (!active) {
            debugMapName = null;
            editMode = EditMode.OFF;
            renderShiftActive = false;
            activeRenderPreset = null;
            BlitzPregameViewRenderer.invalidateDisplayLists();
        } else {
            debugMapName = (mapName == null || mapName.trim().isEmpty()) ? null : mapName.trim();
            BlitzPregameViewRenderer.markMeshDirty();
        }
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc != null && mc.theWorld != null) {
                BarrierVisibilityRangeTicker.requestFullBarrierRemesh();
            }
        } catch (Throwable ignored) {
        }
    }

    public static EditMode getEditMode() {
        return editMode;
    }

    public static boolean isEditModeActive() {
        return editMode != EditMode.OFF;
    }

    public static void setEditMode(EditMode mode) {
        if (!GomodFixes.isBlitzPregameViewAvailable()) return;
        editMode = mode == null ? EditMode.OFF : mode;
        if (editMode != EditMode.OFF && !isEffectivelyActive(Minecraft.getMinecraft())) {
            MapPreset editable = resolveEditablePreset(Minecraft.getMinecraft());
            if (editable != null) {
                setDebugForceActive(true, editable.mapName);
            }
        }
    }

    public static void beginRenderShift(MapPreset preset) {
        activeRenderPreset = preset;
        renderShiftActive = preset != null;
    }

    public static void endRenderShift() {
        renderShiftActive = false;
        activeRenderPreset = null;
    }

    public static boolean isRenderShiftActive() {
        return renderShiftActive && activeRenderPreset != null;
    }

    public static MapPreset getActiveRenderPreset() {
        return activeRenderPreset;
    }

    public static BlockPos raytraceEditableSolid(Minecraft mc, MapPreset preset) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null || preset == null) return null;
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0f);
        Vec3 look = mc.thePlayer.getLook(1.0f);
        BlockPos lastChecked = null;
        for (double dist = 0.0; dist <= EDIT_REACH; dist += EDIT_STEP) {
            double x = eyes.xCoord + look.xCoord * dist;
            double y = eyes.yCoord + look.yCoord * dist;
            double z = eyes.zCoord + look.zCoord * dist;
            BlockPos pos = new BlockPos(x, y, z);
            if (pos.equals(lastChecked)) continue;
            lastChecked = pos;
            if (preset.isBlockEdited(pos)) {
                continue;
            }
            IBlockState state = mc.theWorld.getBlockState(pos);
            Block block = state.getBlock();
            if (block != Blocks.air && block != Blocks.barrier) {
                return pos;
            }
        }
        return null;
    }

    public static BlockPos raytraceRestorableEdit(Minecraft mc, MapPreset preset) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null || preset == null) return null;
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0f);
        Vec3 look = mc.thePlayer.getLook(1.0f);
        BlockPos lastChecked = null;
        for (double dist = 0.0; dist <= EDIT_REACH; dist += EDIT_STEP) {
            double x = eyes.xCoord + look.xCoord * dist;
            double y = eyes.yCoord + look.yCoord * dist;
            double z = eyes.zCoord + look.zCoord * dist;
            BlockPos pos = new BlockPos(x, y, z);
            if (pos.equals(lastChecked)) continue;
            lastChecked = pos;
            if (preset.isBlockEdited(pos)) {
                return pos;
            }
            IBlockState state = mc.theWorld.getBlockState(pos);
            Block block = state.getBlock();
            if (block != Blocks.air && block != Blocks.barrier) {
                return null;
            }
        }
        return null;
    }

    public static boolean handleEditLeftClick(Minecraft mc) {
        if (!isEditModeActive() || mc == null || mc.thePlayer == null || mc.theWorld == null) {
            return false;
        }
        MapPreset preset = resolveActivePreset(mc);
        if (preset == null) return false;

        BlockPos hit = raytraceEditableSolid(mc, preset);
        if (hit == null) return true;

        if (!preset.contains(hit)) {
            long now = System.currentTimeMillis();
            if (now - lastOutOfBoundsWarnMs > 1500L) {
                lastOutOfBoundsWarnMs = now;
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.YELLOW
                        + "Aimed block " + formatPos(hit) + " is outside bounds. Use "
                        + EnumChatFormatting.WHITE + "/pregameview pos1|pos2|autoscan"
                        + EnumChatFormatting.YELLOW + " to expand.");
            }
            return true;
        }

        BlockEditAction.Kind newKind = editMode == EditMode.BARRIER
                ? BlockEditAction.Kind.BARRIER
                : BlockEditAction.Kind.HIDDEN;
        applyBlockEdit(preset, hit, newKind);
        mc.thePlayer.playSound("random.click", 0.5f, editMode == EditMode.BARRIER ? 1.25f : 0.9f);
        return true;
    }

    public static boolean handleEditRightClick(Minecraft mc) {
        if (!isEditModeActive() || mc == null || mc.thePlayer == null || mc.theWorld == null) {
            return false;
        }
        MapPreset preset = resolveActivePreset(mc);
        if (preset == null) return false;

        BlockPos hit = raytraceRestorableEdit(mc, preset);
        if (hit == null) return false;

        applyBlockEdit(preset, hit, BlockEditAction.Kind.NONE);
        mc.thePlayer.playSound("random.click", 0.5f, 1.45f);
        return true;
    }

    public static synchronized boolean applyBlockEdit(MapPreset preset, BlockPos pos, BlockEditAction.Kind newKind) {
        if (pos == null) return false;
        return applyBlockEdit(preset, pos.getX(), pos.getY(), pos.getZ(), newKind);
    }

    public static synchronized boolean applyBlockEdit(
            MapPreset preset, int x, int y, int z, BlockEditAction.Kind newKind) {
        if (preset == null || newKind == null) return false;
        BlockCoord immutable = new BlockCoord(x, y, z);
        BlockEditAction.Kind prev = preset.getEditKind(immutable);
        if (prev == newKind) return false;
        preset.setEditKind(immutable, newKind);
        UNDO_STACK.push(new BlockEditAction(normalizeKey(preset.mapName), immutable, prev, newKind));
        while (UNDO_STACK.size() > 512) {
            UNDO_STACK.removeLast();
        }
        BlitzPregameViewRenderer.markMeshDirty();
        savePresets();
        return true;
    }

    public static synchronized BlockEditAction undoLastEdit() {
        ensureLoaded();
        if (UNDO_STACK.isEmpty()) return null;
        BlockEditAction action = UNDO_STACK.pop();
        MapPreset preset = PRESETS.get(action.mapKey);
        if (preset != null) {
            preset.setEditKind(action.pos, action.previousKind);
            BlitzPregameViewRenderer.markMeshDirty();
            savePresets();
        }
        return action;
    }

    public static synchronized int clearBlocks(MapPreset preset) {
        if (preset == null) return 0;
        int total = preset.hiddenBlocks.size() + preset.barrierBlocks.size();
        preset.hiddenBlocks.clear();
        preset.barrierBlocks.clear();
        BlitzPregameViewRenderer.markMeshDirty();
        savePresets();
        return total;
    }

    public static synchronized boolean resetPresetToDefault(String mapName) {
        ensureLoaded();
        MapPreset def = createDefaultPreset(mapName);
        if (def == null) return false;
        PRESETS.put(normalizeKey(def.mapName), def);
        BlitzPregameViewRenderer.markMeshDirty();
        savePresets();
        return true;
    }

    public static synchronized int autoscanBounds(Minecraft mc, MapPreset preset, int maxRadius) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null || preset == null) return 0;
        int clampedRadius = Math.max(6, Math.min(40, maxRadius));
        BlockPos start = new BlockPos(
                Math.floor(mc.thePlayer.posX),
                Math.floor(mc.thePlayer.posY),
                Math.floor(mc.thePlayer.posZ));
        if (!isOpenAir(mc.theWorld, start)) {
            start = new BlockPos(preset.anchorX, preset.anchorY, preset.anchorZ);
        }

        Set<BlockPos> visited = new HashSet<BlockPos>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<BlockPos>();
        visited.add(start);
        queue.add(start);

        int minX = start.getX(), minY = start.getY(), minZ = start.getZ();
        int maxX = start.getX(), maxY = start.getY(), maxZ = start.getZ();

        int maxVisited = 25000;
        int[] dx = {1, -1, 0, 0, 0, 0};
        int[] dy = {0, 0, 1, -1, 0, 0};
        int[] dz = {0, 0, 0, 0, 1, -1};

        while (!queue.isEmpty() && visited.size() < maxVisited) {
            BlockPos cur = queue.poll();
            if (cur.getX() < minX) minX = cur.getX();
            if (cur.getY() < minY) minY = cur.getY();
            if (cur.getZ() < minZ) minZ = cur.getZ();
            if (cur.getX() > maxX) maxX = cur.getX();
            if (cur.getY() > maxY) maxY = cur.getY();
            if (cur.getZ() > maxZ) maxZ = cur.getZ();

            for (int i = 0; i < 6; i++) {
                BlockPos next = cur.add(dx[i], dy[i], dz[i]);
                if (visited.contains(next)) continue;
                if (Math.abs(next.getX() - start.getX()) > clampedRadius
                        || Math.abs(next.getY() - start.getY()) > clampedRadius
                        || Math.abs(next.getZ() - start.getZ()) > clampedRadius) {
                    continue;
                }
                if (isOpenAir(mc.theWorld, next)) {
                    visited.add(next);
                    queue.add(next);
                } else {
                    if (next.getX() < minX) minX = next.getX();
                    if (next.getY() < minY) minY = next.getY();
                    if (next.getZ() < minZ) minZ = next.getZ();
                    if (next.getX() > maxX) maxX = next.getX();
                    if (next.getY() > maxY) maxY = next.getY();
                    if (next.getZ() > maxZ) maxZ = next.getZ();
                }
            }
        }

        preset.setBounds(minX - 1, minY - 1, minZ - 1, maxX + 1, maxY + 1, maxZ + 1);
        BlitzPregameViewRenderer.markMeshDirty();
        savePresets();
        return visited.size();
    }

    private static boolean isOpenAir(World world, BlockPos pos) {
        Block block = world.getBlockState(pos).getBlock();
        return block == Blocks.air || !block.getMaterial().blocksMovement();
    }

    public static void setPendingPos1(BlockPos pos1) {
        pendingPos1 = pos1;
    }

    public static BlockPos getPendingPos1() {
        return pendingPos1;
    }

    public static String exportPresetJson(MapPreset preset, boolean copyToClipboard) {
        if (preset == null) return "";
        String json = GSON.toJson(toJsonObject(preset));
        if (copyToClipboard) {
            try {
                GuiScreen.setClipboardString(json);
            } catch (Throwable ignored) {
            }
        }
        return json;
    }

    public static String formatPos(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
