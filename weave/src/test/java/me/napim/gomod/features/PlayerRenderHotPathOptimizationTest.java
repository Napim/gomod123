package me.napim.gomod.features;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.BeforeClass;
import org.junit.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public final class PlayerRenderHotPathOptimizationTest {
    private static final String BASE = "com/moonsworth/lunar/client/testhotpath/";
    private static final String CAT_INTERNAL = BASE + "Category";
    private static final String DEF_INTERNAL = BASE + "Def";
    private static final String PLAYER_INTERNAL = BASE + "Player";

    @BeforeClass
    public static void bootstrapMinecraftRegistries() throws Exception {
        Class.forName("net.minecraft.init.Bootstrap").getMethod("register").invoke(null);
    }

    @Test
    public void lunarFitAppearanceSkipsNullCaptureWithoutModelContext() {
        assertFalse(LunarFitAppearance.hasActiveModelContext());
        assertFalse(LunarFitAppearance.beginCapturedModelContextIfNeeded(null));
        assertFalse(LunarFitAppearance.hasActiveModelContext());

        LunarFitAppearance.beginCapturedModelContext(null);
        try {
            assertTrue(LunarFitAppearance.hasActiveModelContext());
            assertTrue(LunarFitAppearance.beginCapturedModelContextIfNeeded(null));
            LunarFitAppearance.endCapturedModelContext();
        } finally {
            LunarFitAppearance.endCapturedModelContext();
        }
        assertFalse(LunarFitAppearance.hasActiveModelContext());
    }

    @Test
    public void gomodCosmeticAppearanceFastPathHandlesUnknownAndPeerUuids() {
        UUID unknown = UUID.randomUUID();
        UUID peerId = UUID.randomUUID();
        assertFalse(GomodCosmeticAppearance.mayHaveCustomAppearance(unknown));
        assertSame(GomodCosmeticAppearance.DEFAULT, GomodCosmeticAppearance.get(unknown, 1234L));

        JsonArray snapshot = new JsonArray();
        JsonObject row = new JsonObject();
        row.addProperty("playerUuid", peerId.toString().replace("-", ""));
        row.addProperty("cosmeticAppearanceStatePresent", true);
        row.addProperty("lunarFullAccessShareEnabled", true);
        JsonArray cosmetics = new JsonArray();
        JsonObject item = new JsonObject();
        item.addProperty("id", 5117);
        item.addProperty("hue", 45.0);
        item.addProperty("saturation", 1.25);
        item.addProperty("brightness", 1.1);
        cosmetics.add(item);
        row.add("cosmeticAppearance", cosmetics);
        snapshot.add(row);

        try {
            GomodCosmeticAppearance.acceptPeers(snapshot);
            assertTrue(GomodCosmeticAppearance.mayHaveCustomAppearance(peerId));
            assertFalse(GomodCosmeticAppearance.mayHaveCustomAppearance(unknown));
            assertSame(GomodCosmeticAppearance.DEFAULT, GomodCosmeticAppearance.get(unknown, 5117L));
        } finally {
            GomodCosmeticAppearance.acceptPeers(new JsonArray());
        }
        assertFalse(GomodCosmeticAppearance.mayHaveCustomAppearance(peerId));
    }

    @Test
    public void savedCosmeticAppearanceRequiresAnActiveFullAccessConnection() throws Exception {
        Field preference = LunarOnlineStatus.class.getDeclaredField("fullAccessPreferenceEnabled");
        preference.setAccessible(true);
        Field route = LunarOnlineStatus.class.getDeclaredField("fullAccessRuntimeRouteEnabled");
        route.setAccessible(true);
        Field response = LunarOnlineStatus.class.getDeclaredField("fullAccessRenderResponseMs");
        response.setAccessible(true);
        Field saved = GomodCosmeticAppearance.class.getDeclaredField("saved");
        saved.setAccessible(true);
        boolean oldPreference = preference.getBoolean(null);
        boolean oldRoute = route.getBoolean(null);
        long oldResponse = response.getLong(null);
        Object oldSaved = saved.get(null);
        long id = 5117L;
        GomodCosmeticAppearance.Values edited = new GomodCosmeticAppearance.Values(45, 1.25, 1.1);
        try {
            saved.set(null, Collections.singletonMap(id, edited));
            preference.setBoolean(null, true);
            route.setBoolean(null, true);
            response.setLong(null, System.currentTimeMillis());
            assertSame(edited, GomodCosmeticAppearance.get(null, id));
            assertTrue(GomodCosmeticAppearance.mayHaveCustomAppearance(null));

            response.setLong(null, 0L);
            assertSame(GomodCosmeticAppearance.DEFAULT, GomodCosmeticAppearance.get(null, id));
            assertFalse(GomodCosmeticAppearance.mayHaveCustomAppearance(null));

            response.setLong(null, System.currentTimeMillis() - 180_000L);
            assertSame(GomodCosmeticAppearance.DEFAULT, GomodCosmeticAppearance.get(null, id));

            response.setLong(null, System.currentTimeMillis());
            assertSame(edited, GomodCosmeticAppearance.get(null, id));

            route.setBoolean(null, false);
            assertSame(GomodCosmeticAppearance.DEFAULT, GomodCosmeticAppearance.get(null, id));
            route.setBoolean(null, true);

            preference.setBoolean(null, false);
            assertSame(GomodCosmeticAppearance.DEFAULT, GomodCosmeticAppearance.get(null, id));

            preference.setBoolean(null, true);
            assertSame(edited, GomodCosmeticAppearance.get(null, id));
        } finally {
            preference.setBoolean(null, oldPreference);
            route.setBoolean(null, oldRoute);
            response.setLong(null, oldResponse);
            saved.set(null, oldSaved);
        }
    }

    @Test
    public void cosmeticRenderContextCachesAndClearsImplicitScanState() throws Exception {
        // Test through LunarCosmeticRenderContext directly; without a real EntityPlayer subclass
        // player-specific caching is a no-op, while clear() and state reads remain safe.
        assertEquals(0, LunarCosmeticRenderContext.cachedImplicitCosmeticScanState());
        LunarCosmeticRenderContext.cacheImplicitCosmeticScanState(false);
        assertEquals(0, LunarCosmeticRenderContext.cachedImplicitCosmeticScanState());

        // Verify Frame fields reset cleanly on clear().
        Class<?> frameClass = Class.forName(LunarCosmeticRenderContext.class.getName() + "$Frame");
        Constructor<?> ctor = frameClass.getDeclaredConstructor();
        ctor.setAccessible(true);
        Object frame = ctor.newInstance();
        Field scanField = frameClass.getDeclaredField("implicitCosmeticScanState");
        scanField.setAccessible(true);
        scanField.setByte(frame, (byte) -1);
        assertEquals((byte) -1, scanField.getByte(frame));
        Method clearMethod = frameClass.getDeclaredMethod("clear");
        clearMethod.setAccessible(true);
        clearMethod.invoke(frame);
        assertEquals((byte) 0, scanField.getByte(frame));
    }

    @Test
    public void neutralAppearanceScopeSkipsGlQueriesInBindAndDrawHooks() {
        LunarCosmeticAppearanceRenderer.begin(null, null);
        try {
            LunarCosmeticAppearanceRenderer.afterMinecraftTextureBind(42);
            LunarCosmeticAppearanceRenderer.afterTextureBind();
            LunarCosmeticSizeRenderer.beginDraw(null);
            LunarCosmeticSizeRenderer.endDraw();
        } finally {
            LunarCosmeticAppearanceRenderer.end();
        }
    }

    @Test
    public void wearableSlotKeyMatchesMixedAndUpperCaseCategories() {
        assertEquals("HAT", LunarCosmeticAppearanceRenderer.wearableSlotKey("HAT"));
        assertEquals("HAT", LunarCosmeticAppearanceRenderer.wearableSlotKey("hat"));
        assertEquals("HAT", LunarCosmeticAppearanceRenderer.wearableSlotKey("HEADWEAR"));
        assertEquals("HAT", LunarCosmeticAppearanceRenderer.wearableSlotKey("headwear"));
        assertEquals("BODYWEAR", LunarCosmeticAppearanceRenderer.wearableSlotKey("BODYWEAR"));
        assertEquals("BODYWEAR", LunarCosmeticAppearanceRenderer.wearableSlotKey("BODYWEAR_UI"));
        assertEquals("PET", LunarCosmeticAppearanceRenderer.wearableSlotKey("PET"));
        assertEquals("WINGS", LunarCosmeticAppearanceRenderer.wearableSlotKey("WINGS"));
        assertNull(LunarCosmeticAppearanceRenderer.wearableSlotKey("CLOAK"));
        assertNull(LunarCosmeticAppearanceRenderer.wearableSlotKey("cloak"));
        assertNull(LunarCosmeticAppearanceRenderer.wearableSlotKey("EMOTE"));
        assertNull(LunarCosmeticAppearanceRenderer.wearableSlotKey("BADGE"));
    }

    @Test
    public void multiSameTypeConsumerFastPathSkipsReflectionWhenNoSlotOverflow() throws Exception {
        BytecodeLoader loader = new BytecodeLoader();
        Class<?> categoryClass = loader.define(CAT_INTERNAL, enumClassClean(CAT_INTERNAL, "HAT", "PET", "CLOAK"));
        Class<?> defClass = loader.define(DEF_INTERNAL, cosmeticDefinitionClass());
        Class<?> playerClass = loader.define(PLAYER_INTERNAL, playerWithWornClass());

        Object hatEnum = Enum.valueOf(categoryClass.asSubclass(Enum.class), "HAT");
        Object petEnum = Enum.valueOf(categoryClass.asSubclass(Enum.class), "PET");
        Object cloakEnum = Enum.valueOf(categoryClass.asSubclass(Enum.class), "CLOAK");
        Constructor<?> defCtor = defClass.getConstructor(long.class, String.class, Object.class,
                categoryClass, boolean.class, long.class, Instant.class, List.class, List.class,
                boolean.class, Object.class, Object.class, boolean.class);
        Object hat1 = defCtor.newInstance(101L, "Hat1", null, hatEnum, true, -1L, null,
                Collections.emptyList(), Collections.emptyList(), false, null, null, false);
        Object pet1 = defCtor.newInstance(201L, "Pet1", null, petEnum, true, -1L, null,
                Collections.emptyList(), Collections.emptyList(), false, null, null, false);
        Object pet2 = defCtor.newInstance(202L, "Pet2", null, petEnum, true, -1L, null,
                Collections.emptyList(), Collections.emptyList(), false, null, null, false);
        Object cloak1 = defCtor.newInstance(301L, "Cloak1", null, cloakEnum, true, -1L, null,
                Collections.emptyList(), Collections.emptyList(), false, null, null, false);

        Object playerNoOverflow = playerClass.getConstructor(List.class)
                .newInstance(Arrays.asList(hat1, pet1, pet2, cloak1));
        Consumer<Object> originalConsumer = item -> { };

        Field loadedField = ConfigManager.class.getDeclaredField("loaded");
        Field corruptField = ConfigManager.class.getDeclaredField("loadedFromCorruptConfig");
        Field multiField = ConfigManager.class.getDeclaredField("lunarTweaksAllowMultipleSameTypeCosmetics");
        loadedField.setAccessible(true);
        corruptField.setAccessible(true);
        multiField.setAccessible(true);
        boolean prevLoaded = loadedField.getBoolean(null);
        boolean prevCorrupt = corruptField.getBoolean(null);
        boolean prevMulti = multiField.getBoolean(null);
        try {
            loadedField.setBoolean(null, true);
            corruptField.setBoolean(null, true);
            multiField.setBoolean(null, true);

            // Player has no slot overflow (1 HAT, 2 PETs (cap=2), 1 CLOAK) -> must return exact consumer
            // without touching bridge$getUniqueID or bridge$getCosmetics (neither exists on playerClass!).
            Consumer<?> result = LunarCosmeticAppearanceRenderer.wrapMultiSameTypeHatConsumer(
                    Collections.emptyList(), originalConsumer, playerNoOverflow);
            assertSame(originalConsumer, result);
        } finally {
            multiField.setBoolean(null, prevMulti);
            corruptField.setBoolean(null, prevCorrupt);
            loadedField.setBoolean(null, prevLoaded);
        }
    }

    @Test
    public void configHiddenCosmeticFlagAndDisguiseFastGatesStayAccurate() throws Exception {
        Field loadedField = ConfigManager.class.getDeclaredField("loaded");
        Field corruptField = ConfigManager.class.getDeclaredField("loadedFromCorruptConfig");
        Field listField = ConfigManager.class.getDeclaredField("lunarTweaksHiddenCosmeticPlayers");
        Field flagField = ConfigManager.class.getDeclaredField("lunarTweaksHasHiddenCosmeticPlayers");
        loadedField.setAccessible(true);
        corruptField.setAccessible(true);
        listField.setAccessible(true);
        flagField.setAccessible(true);

        boolean prevLoaded = loadedField.getBoolean(null);
        boolean prevCorrupt = corruptField.getBoolean(null);
        boolean prevFlag = flagField.getBoolean(null);
        @SuppressWarnings("unchecked")
        List<String> list = (List<String>) listField.get(null);
        List<String> snapshot = Arrays.asList(list.toArray(new String[0]));
        try {
            loadedField.setBoolean(null, true);
            corruptField.setBoolean(null, true);
            list.clear();
            flagField.setBoolean(null, false);

            assertFalse(ConfigManager.hasLunarTweaksHiddenCosmeticPlayers());
            assertTrue(ConfigManager.addLunarTweaksHiddenCosmeticPlayer("HotPathTest"));
            assertTrue(ConfigManager.hasLunarTweaksHiddenCosmeticPlayers());
            assertTrue(ConfigManager.removeLunarTweaksHiddenCosmeticPlayer("HotPathTest"));
            assertFalse(ConfigManager.hasLunarTweaksHiddenCosmeticPlayers());
        } finally {
            list.clear();
            list.addAll(snapshot);
            flagField.setBoolean(null, prevFlag);
            corruptField.setBoolean(null, prevCorrupt);
            loadedField.setBoolean(null, prevLoaded);
        }

        // RemoteDisguiseManager / LunarRemoteDisguiseCosmetics empty fast-path & ThreadLocal retention
        assertFalse(RemoteDisguiseManager.hasEntries());
        assertFalse(RemoteDisguiseManager.hasManualDisguiseTarget(UUID.randomUUID()));
        assertFalse(LunarRemoteDisguiseCosmetics.shouldHideBridge(new Object()));
        LunarRemoteDisguiseCosmetics.beginPlayerRender(new Object());
        assertFalse(LunarRemoteDisguiseCosmetics.shouldHideCurrentPlayer());
        LunarRemoteDisguiseCosmetics.endPlayerRender();
        assertFalse(LunarRemoteDisguiseCosmetics.shouldHideCurrentPlayer());
        assertFalse(GomodPeerLunarFullAccess.shouldHideLunarFeatures(UUID.randomUUID()));
    }

    private static byte[] enumClassClean(String internalName, String... constants) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        String desc = "L" + internalName + ";";
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER | Opcodes.ACC_ENUM,
                internalName, "Ljava/lang/Enum<" + desc + ">;", "java/lang/Enum", null);
        for (String constant : constants) {
            cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_ENUM,
                    constant, desc, null, null);
        }
        cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                "$VALUES", "[" + desc, null, null);

        MethodVisitor init = cw.visitMethod(Opcodes.ACC_PRIVATE, "<init>", "(Ljava/lang/String;I)V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitVarInsn(Opcodes.ALOAD, 1);
        init.visitVarInsn(Opcodes.ILOAD, 2);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Enum", "<init>", "(Ljava/lang/String;I)V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();

        MethodVisitor values = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "values", "()[" + desc, null, null);
        values.visitCode();
        values.visitFieldInsn(Opcodes.GETSTATIC, internalName, "$VALUES", "[" + desc);
        values.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "[" + desc, "clone", "()Ljava/lang/Object;", false);
        values.visitTypeInsn(Opcodes.CHECKCAST, "[" + desc);
        values.visitInsn(Opcodes.ARETURN);
        values.visitMaxs(0, 0);
        values.visitEnd();

        MethodVisitor valueOf = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "valueOf", "(Ljava/lang/String;)" + desc, null, null);
        valueOf.visitCode();
        valueOf.visitLdcInsn(org.objectweb.asm.Type.getObjectType(internalName));
        valueOf.visitVarInsn(Opcodes.ALOAD, 0);
        valueOf.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Enum", "valueOf", "(Ljava/lang/Class;Ljava/lang/String;)Ljava/lang/Enum;", false);
        valueOf.visitTypeInsn(Opcodes.CHECKCAST, internalName);
        valueOf.visitInsn(Opcodes.ARETURN);
        valueOf.visitMaxs(0, 0);
        valueOf.visitEnd();

        MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.visitCode();
        clinit.visitIntInsn(Opcodes.BIPUSH, constants.length);
        clinit.visitTypeInsn(Opcodes.ANEWARRAY, internalName);
        for (int i = 0; i < constants.length; i++) {
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitIntInsn(Opcodes.BIPUSH, i);
            clinit.visitTypeInsn(Opcodes.NEW, internalName);
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitLdcInsn(constants[i]);
            clinit.visitIntInsn(Opcodes.BIPUSH, i);
            clinit.visitMethodInsn(Opcodes.INVOKESPECIAL, internalName, "<init>", "(Ljava/lang/String;I)V", false);
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitFieldInsn(Opcodes.PUTSTATIC, internalName, constants[i], desc);
            clinit.visitInsn(Opcodes.AASTORE);
        }
        clinit.visitFieldInsn(Opcodes.PUTSTATIC, internalName, "$VALUES", "[" + desc);
        clinit.visitInsn(Opcodes.RETURN);
        clinit.visitMaxs(0, 0);
        clinit.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] cosmeticDefinitionClass() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        String catDesc = "L" + CAT_INTERNAL + ";";
        String ctorDesc = "(JLjava/lang/String;Ljava/lang/Object;" + catDesc
                + "ZJLjava/time/Instant;Ljava/util/List;Ljava/util/List;ZLjava/lang/Object;Ljava/lang/Object;Z)V";
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, DEF_INTERNAL, null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "id", "J", null, null);
        cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "name", "Ljava/lang/String;", null, null);
        cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "resource", "Ljava/lang/Object;", null, null);
        cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "category", catDesc, null, null);

        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", ctorDesc, null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitVarInsn(Opcodes.LLOAD, 1);
        mv.visitFieldInsn(Opcodes.PUTFIELD, DEF_INTERNAL, "id", "J");
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitVarInsn(Opcodes.ALOAD, 3);
        mv.visitFieldInsn(Opcodes.PUTFIELD, DEF_INTERNAL, "name", "Ljava/lang/String;");
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitVarInsn(Opcodes.ALOAD, 4);
        mv.visitFieldInsn(Opcodes.PUTFIELD, DEF_INTERNAL, "resource", "Ljava/lang/Object;");
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitVarInsn(Opcodes.ALOAD, 5);
        mv.visitFieldInsn(Opcodes.PUTFIELD, DEF_INTERNAL, "category", catDesc);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] playerWithWornClass() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, PLAYER_INTERNAL, null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "worn", "Ljava/util/List;", null, null);

        MethodVisitor ctor = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(Ljava/util/List;)V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitVarInsn(Opcodes.ALOAD, 1);
        ctor.visitFieldInsn(Opcodes.PUTFIELD, PLAYER_INTERNAL, "worn", "Ljava/util/List;");
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(0, 0);
        ctor.visitEnd();

        MethodVisitor worn = cw.visitMethod(Opcodes.ACC_PUBLIC, "bridge$getWornCosmetics", "()Ljava/util/List;", null, null);
        worn.visitCode();
        worn.visitVarInsn(Opcodes.ALOAD, 0);
        worn.visitFieldInsn(Opcodes.GETFIELD, PLAYER_INTERNAL, "worn", "Ljava/util/List;");
        worn.visitInsn(Opcodes.ARETURN);
        worn.visitMaxs(0, 0);
        worn.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static final class BytecodeLoader extends ClassLoader {
        BytecodeLoader() {
            super(PlayerRenderHotPathOptimizationTest.class.getClassLoader());
        }

        Class<?> define(String internalName, byte[] bytes) {
            return defineClass(internalName.replace('/', '.'), bytes, 0, bytes.length);
        }
    }
}
