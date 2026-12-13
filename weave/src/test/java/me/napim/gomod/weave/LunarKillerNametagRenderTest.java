package me.napim.gomod.weave;

import org.junit.Assume;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.File;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public class LunarKillerNametagRenderTest {
    @Test
    public void currentLunarRendererAddsKillerAfterChoosingNativeRows() throws Exception {
        File file = new File(System.getProperty("user.home"),
                ".lunarclient/offline/multiver/legacy-0.1.0-SNAPSHOT-all-nomappings.jar");
        Assume.assumeTrue(file.isFile());
        int renderers = 0;
        try (JarFile jar = new JarFile(file)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (!entry.getName().endsWith(".class")) continue;
                byte[] original;
                try (InputStream input = jar.getInputStream(entry)) {
                    original = LunarCompatibilityManifest.readBounded(input, 4194304);
                }
                if (!LunarNativeLayoutDiscovery.contains(original, "lunar$renderName")
                        || !LunarNativeLayoutDiscovery.contains(original, "impl$drawLabel")
                        || !LunarNativeLayoutDiscovery.contains(original, "getLines")) continue;
                renderers++;
                byte[] patched = LunarNametagDisguiseTransform.transform(LunarNametagDisguiseTransform.TARGET, original);
                assertNotNull(patched);
                ClassNode renderer = new ClassNode();
                new ClassReader(patched).accept(renderer, ClassReader.EXPAND_FRAMES);
                assertEquals(1, countKillerHooksBeforeListIterator(renderer));
            }
        }
        assertEquals(1, renderers);
    }

    private static int countKillerHooksBeforeListIterator(ClassNode renderer) {
        int found = 0;
        for (MethodNode method : renderer.methods) {
            for (AbstractInsnNode insn : method.instructions) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                if (!"withKillerNametagRow".equals(call.name) || !(call.getNext() instanceof MethodInsnNode)) {
                    continue;
                }
                MethodInsnNode next = (MethodInsnNode) call.getNext();
                if ("java/util/List".equals(next.owner) && "iterator".equals(next.name)) found++;
            }
        }
        return found;
    }
}
