package me.napim.gomod.features;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class SelfOpacityRenderManagerTest {
    @Test
    public void directWorldEntityDrawQueuesLocalPlayerForTransparency() throws Exception {
        Class.forName("net.minecraft.init.Bootstrap").getMethod("register").invoke(null);
        Class<?> minecraft = Class.forName("net.minecraft.client.Minecraft");
        Class<?> entity = Class.forName("net.minecraft.entity.Entity");
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field unsafeField = unsafeType.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Object unsafe = unsafeField.get(null);
        Method allocate = unsafeType.getMethod("allocateInstance", Class.class);
        Object mc = allocate.invoke(unsafe, minecraft);
        Field worldField = minecraft.getField("theWorld");
        Field playerField = minecraft.getField("thePlayer");
        Field settingsField = minecraft.getField("gameSettings");
        Object world = allocate.invoke(unsafe, worldField.getType());
        Object player = allocate.invoke(unsafe, playerField.getType());
        Object settings = allocate.invoke(unsafe, settingsField.getType());
        worldField.set(mc, world);
        playerField.set(mc, player);
        entity.getField("worldObj").set(player, world);
        settingsField.set(mc, settings);
        settingsField.getType().getField("thirdPersonView").setInt(settings, 1);

        Map<Field, Object> original = new LinkedHashMap<>();
        try {
            setStatic(original, minecraft, "theMinecraft", mc);
            setStatic(original, ConfigManager.class, "loaded", true);
            setStatic(original, ConfigManager.class, "selfOpacityEnabled", true);
            setStatic(original, ConfigManager.class, "selfOpacityAlpha", 0.4f);
            setStatic(original, ConfigManager.class, "selfOpacityDisableDuringBlindness", false);
            setStatic(original, SelfOpacity.class, "deferredEntity", null);
            setStatic(original, SelfOpacity.class, "deferredPartialTicks", 0.0f);
            assertTrue((Boolean) SelfOpacity.class.getMethod("shouldApplyToEntity", entity).invoke(null, player));

            Class<?> renderManager = Class.forName("net.minecraft.client.renderer.entity.RenderManager");
            Object manager = allocate.invoke(unsafe, renderManager);
            Method defer = SelfOpacity.class.getMethod("deferAtRenderManagerIfNeeded",
                    renderManager, entity, float.class);
            Field weaveRuntime = SelfOpacity.class.getDeclaredField("WEAVE_RUNTIME");
            weaveRuntime.setAccessible(true);
            if (!weaveRuntime.getBoolean(null)) {
                assertNull(defer.invoke(null, manager, player, 0.25f));
            }

            MountHeadDim.beginWorldRenderEntitiesPass();
            try {
                assertEquals("The immediate opaque draw must be cancelled", Boolean.FALSE,
                        defer.invoke(null, manager, player, 0.25f));
                assertTrue("The local player must be queued for the opacity pass", SelfOpacity.hasDeferredRender());
            } finally {
                MountHeadDim.endWorldRenderEntitiesPass();
            }
        } finally {
            for (Map.Entry<Field, Object> field : original.entrySet()) field.getKey().set(null, field.getValue());
        }
    }

    private static void setStatic(Map<Field, Object> original, Class<?> owner, String name, Object value)
            throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        original.put(field, field.get(null));
        field.set(null, value);
    }
}
