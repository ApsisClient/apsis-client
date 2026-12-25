package dev.apsis.forge.asm;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Hit Color: in RendererLivingEntity.setBrightness the hurt tint is pushed as the constants
 * 1.0, 0.0, 0.0, 0.3 (r, g, b, strength). Replace those four constants with calls into
 * HitColorHook so the tint follows the module settings. If the pattern isn't found the class
 * is left untouched (vanilla red tint).
 */
public final class HitColorTransformer implements IClassTransformer {
    private static final String TARGET = "net.minecraft.client.renderer.entity.RendererLivingEntity";
    private static final String HOOK = "dev/apsis/forge/HitColorHook";

    @Override
    public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !TARGET.equals(transformedName)) return bytes;
        try {
            ClassNode cn = new ClassNode();
            new ClassReader(bytes).accept(cn, 0);
            boolean patched = false;
            for (MethodNode m : cn.methods) {
                //#if MC>=10800
                if (!(m.name.equals("func_177092_a") || m.name.equals("setBrightness"))) continue;
                if (!m.desc.endsWith("FZ)Z")) continue;
                //#endif
                patched |= patch(m);
            }
            if (!patched) {
                System.out.println("[Apsis] Hit Color: tint pattern not found, leaving vanilla.");
                return bytes;
            }
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cn.accept(cw);
            System.out.println("[Apsis] Hit Color: patched " + TARGET);
            return cw.toByteArray();
        } catch (Throwable t) {
            System.out.println("[Apsis] Hit Color: patch failed, leaving vanilla: " + t);
            return bytes;
        }
    }

    /** Finds LDC 0.3F and the three float constants pushed before it (1, 0, 0). */
    private static boolean patch(MethodNode m) {
        //#if MC<10800
        // 1.7.10: GL11.glColor4f(brightness, 0, 0, 0.4F) before each red pass.
        boolean found17 = false;
        for (AbstractInsnNode n = m.instructions.getFirst(); n != null; n = n.getNext()) {
            if (!(n instanceof LdcInsnNode) || !Float.valueOf(0.4f).equals(((LdcInsnNode) n).cst)) continue;
            AbstractInsnNode c = n.getNext();
            if (!(c instanceof MethodInsnNode) || !((MethodInsnNode) c).name.equals("glColor4f")) continue;
            ((MethodInsnNode) c).owner = HOOK;
            ((MethodInsnNode) c).name = "tint";
            found17 = true;
        }
        if (true) return found17;
        //#endif
        for (AbstractInsnNode n = m.instructions.getFirst(); n != null; n = n.getNext()) {
            if (!(n instanceof LdcInsnNode) || !Float.valueOf(0.3f).equals(((LdcInsnNode) n).cst)) continue;
            AbstractInsnNode[] consts = new AbstractInsnNode[3];
            int found = 0;
            for (AbstractInsnNode p = n.getPrevious(); p != null && found < 3; p = p.getPrevious()) {
                int op = p.getOpcode();
                if (op == Opcodes.FCONST_0 || op == Opcodes.FCONST_1 || op == Opcodes.FCONST_2 || p instanceof LdcInsnNode) consts[found++] = p;
            }
            if (found < 3) return false;
            // consts[0] = blue (0), consts[1] = green (0), consts[2] = red (1)
            if (consts[2].getOpcode() != Opcodes.FCONST_1 || consts[1].getOpcode() != Opcodes.FCONST_0 || consts[0].getOpcode() != Opcodes.FCONST_0) return false;
            m.instructions.set(consts[2], call("r"));
            m.instructions.set(consts[1], call("g"));
            m.instructions.set(consts[0], call("b"));
            m.instructions.set(n, call("a"));
            return true;
        }
        return false;
    }

    private static MethodInsnNode call(String name) {
        return new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, name, "()F", false);
    }
}
