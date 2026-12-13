package me.napim.gomod.weave;

import java.io.File;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.junit.Test;
import org.junit.Assume;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import static org.junit.Assert.*;

public class LunarEventBarTransformTest {
    @Test public void changesOnlyLiveBossRendererOnce() throws Exception {
        File file = new File(System.getProperty("user.home"), ".lunarclient/offline/multiver/lunar.jar");
        Assume.assumeTrue(file.isFile());
        int matches = 0;
        try (JarFile jar = new JarFile(file)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.startsWith("com/moonsworth/lunar/client/") || !name.contains("$")
                        || !name.endsWith(".class")) continue;
                try (InputStream input = jar.getInputStream(entry)) {
                    byte[] bytes = LunarCompatibilityManifest.readBounded(input, 4194304);
                    byte[] result = LunarEventBarTransform.transform(name, bytes);
                    if (result == null) continue;
                    matches++;
                    ClassNode patched = new ClassNode();
                    new ClassReader(result).accept(patched, ClassReader.EXPAND_FRAMES);
                    assertTrue(LunarNativeLayoutDiscovery.contains(result, "keepLunarBossWidget"));
                    assertTrue(LunarNativeLayoutDiscovery.contains(result, "showNativeLunarHealth"));
                    assertTrue(LunarNativeLayoutDiscovery.contains(result, "afterLunarBar"));
                    assertTrue("Reserve the timer's layout height before Lunar positions the widget",
                            hasHeightReservation(patched, "\\(Z\\)Z"));
                    assertTrue("Keep the reserved height after Lunar sizes the empty or populated bar",
                            hasHeightReservation(patched, "\\(L[^;]+;FFF\\)V"));
                    assertNull(LunarEventBarTransform.transform(name, result));
                }
            }
        }
        assertEquals(1, matches);
    }

    private static boolean hasHeightReservation(ClassNode node, String descriptorPattern) {
        for (MethodNode method : node.methods) {
            if (!method.desc.matches(descriptorPattern)) continue;
            for (AbstractInsnNode insn : method.instructions) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                if ("reserveLunarBossWidgetHeight".equals(call.name) && insn.getNext() instanceof MethodInsnNode
                        && "(FF)V".equals(((MethodInsnNode) insn.getNext()).desc)) {
                    return true;
                }
            }
        }
        return false;
    }
}
