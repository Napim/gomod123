package me.napim.gomod.weave;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Keep the timer and native progress draw in the same Lunar HUD transform. */
final class LunarEventBarTransform {
    private static final String TIMER = "me/napim/gomod/features/DeathmatchTimerBossBar";

    static boolean isLoadedTarget(Class<?> type) {
        String name = type.getName();
        if (!name.startsWith("com.moonsworth.lunar.client.") || !name.contains("$")) return false;
        try {
            for (java.lang.reflect.Method method : type.getDeclaredMethods()) {
                if (method.getReturnType() != void.class || method.getParameterCount() != 4) continue;
                Class<?>[] args = method.getParameterTypes();
                if (args[1] == float.class && args[2] == float.class && args[3] == float.class) {
                    try (java.io.InputStream input = type.getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
                        return input != null && LunarNativeLayoutDiscovery.contains(
                                LunarCompatibilityManifest.readBounded(input, 4194304), "getBossTextColor");
                    }
                }
            }
        } catch (Exception | LinkageError unavailable) {
            return false;
        }
        return false;
    }

    static byte[] transform(String name, byte[] bytes) {
        if (!name.startsWith("com/moonsworth/lunar/client/") || !name.contains("$")
                || !LunarNativeLayoutDiscovery.contains(bytes, "getBossTextColor")
                || !LunarNativeLayoutDiscovery.contains(bytes, "bridge$getStringWidth")) return null;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        MethodNode renderer = null;
        MethodNode visibility = null;
        JumpInsnNode guard = null;
        for (MethodNode method : node.methods) {
            if ("(Z)Z".equals(method.desc)) {
                for (AbstractInsnNode insn : method.instructions) {
                    if (!(insn instanceof MethodInsnNode)) continue;
                    MethodInsnNode call = (MethodInsnNode) insn;
                    if ("java/util/List".equals(call.owner) && "isEmpty".equals(call.name)) {
                        if (visibility != null) return null;
                        visibility = method;
                    }
                }
            }
            if (!method.desc.matches("\\(L[^;]+;FFF\\)V") || (method.access & Opcodes.ACC_STATIC) != 0) continue;
            boolean measuresTitle = false;
            boolean usesHudWidth = false;
            JumpInsnNode candidate = null;
            for (AbstractInsnNode insn : method.instructions) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                if (TIMER.equals(call.owner)) return null;
                if ("bridge$getStringWidth".equals(call.name)) measuresTitle = true;
                if ("getWidth".equals(call.name) && "()F".equals(call.desc)) usesHudWidth = true;
                if (candidate == null && "java/lang/Boolean".equals(call.owner)
                        && "booleanValue".equals(call.name) && call.getNext().getOpcode() == Opcodes.IFEQ) {
                    candidate = (JumpInsnNode) call.getNext();
                }
            }
            if (!measuresTitle || !usesHudWidth || candidate == null) continue;
            boolean drawsBar = false;
            for (AbstractInsnNode i = candidate.getNext(); i != null && i != candidate.label; i = i.getNext()) {
                if (i instanceof MethodInsnNode && ((MethodInsnNode) i).desc.endsWith(";FFFFF)V")) {
                    drawsBar = true;
                }
            }
            if (!drawsBar) continue;
            if (renderer != null) return null;
            renderer = method;
            guard = candidate;
        }
        if (renderer == null || visibility == null) return null;
        BossSizeUpdate bossSize = findBossSizeUpdate(node, renderer);
        if (bossSize != null) {
            // Lunar derives the widget height from the server's bar count. The timer
            // itself occupies one row even when the compass is not providing a title.
            renderer.instructions.insertBefore(bossSize.resize, reserveHeight(bossSize.rowHeight));
        }
        for (AbstractInsnNode insn : visibility.instructions.toArray()) {
            if (insn.getOpcode() == Opcodes.IRETURN) {
                if (bossSize != null) {
                    // Set the minimum before Lunar resolves the widget's center or bottom anchor.
                    InsnList bounds = new InsnList();
                    bounds.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    bounds.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    bounds.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, node.name, "getWidth", "()F", false));
                    bounds.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    bounds.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, node.name, "getHeight", "()F", false));
                    bounds.add(reserveHeight(bossSize.rowHeight));
                    bounds.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, bossSize.resize.owner,
                            bossSize.resize.name, bossSize.resize.desc, false));
                    visibility.instructions.insertBefore(insn, bounds);
                }
                visibility.instructions.insertBefore(insn, new MethodInsnNode(Opcodes.INVOKESTATIC,
                        TIMER, "keepLunarBossWidget", "(Z)Z", false));
            }
        }
        renderer.instructions.insertBefore(guard, new MethodInsnNode(Opcodes.INVOKESTATIC,
                TIMER, "showNativeLunarHealth", "(Z)Z", false));
        // Lunar draws the fill at (x, y + 9) and centers its title within getWidth().
        InsnList caption = new InsnList();
        caption.add(new VarInsnNode(Opcodes.FLOAD, 2));
        caption.add(new VarInsnNode(Opcodes.FLOAD, 3));
        caption.add(new VarInsnNode(Opcodes.ALOAD, 0));
        caption.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, node.name, "getWidth", "()F", false));
        caption.add(new MethodInsnNode(Opcodes.INVOKESTATIC, TIMER, "afterLunarBar", "(FFF)V", false));
        renderer.instructions.insertBefore(renderer.instructions.getFirst(), caption);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static InsnList reserveHeight(float rowHeight) {
        InsnList instructions = new InsnList();
        instructions.add(new LdcInsnNode(rowHeight));
        instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, TIMER,
                "reserveLunarBossWidgetHeight", "(FF)F", false));
        return instructions;
    }

    private static BossSizeUpdate findBossSizeUpdate(ClassNode node, MethodNode renderer) {
        BossSizeUpdate result = null;
        for (AbstractInsnNode insn : renderer.instructions) {
            if (!(insn instanceof MethodInsnNode) || insn.getOpcode() != Opcodes.INVOKEVIRTUAL) continue;
            MethodInsnNode resize = (MethodInsnNode) insn;
            if (!"(FF)V".equals(resize.desc)
                    || !(node.name.equals(resize.owner) || node.superName.equals(resize.owner))) continue;
            AbstractInsnNode multiply = previousOpcode(resize);
            if (multiply == null || multiply.getOpcode() != Opcodes.FMUL) continue;
            AbstractInsnNode rowHeight = previousOpcode(multiply);
            if (!(rowHeight instanceof LdcInsnNode) || !(((LdcInsnNode) rowHeight).cst instanceof Float)) continue;
            AbstractInsnNode convertSize = previousOpcode(rowHeight);
            if (convertSize == null || convertSize.getOpcode() != Opcodes.I2F) continue;
            AbstractInsnNode listSize = previousOpcode(convertSize);
            if (!(listSize instanceof MethodInsnNode)) continue;
            MethodInsnNode size = (MethodInsnNode) listSize;
            if (!"java/util/List".equals(size.owner) || !"size".equals(size.name) || !"()I".equals(size.desc)) continue;
            float height = (Float) ((LdcInsnNode) rowHeight).cst;
            if (height <= 0 || !Float.isFinite(height) || result != null) return null;
            result = new BossSizeUpdate(resize, height);
        }
        return result;
    }

    private static AbstractInsnNode previousOpcode(AbstractInsnNode insn) {
        AbstractInsnNode previous = insn.getPrevious();
        while (previous != null && previous.getOpcode() < 0) previous = previous.getPrevious();
        return previous;
    }

    private static final class BossSizeUpdate {
        final MethodInsnNode resize;
        final float rowHeight;

        BossSizeUpdate(MethodInsnNode resize, float rowHeight) {
            this.resize = resize;
            this.rowHeight = rowHeight;
        }
    }
}
