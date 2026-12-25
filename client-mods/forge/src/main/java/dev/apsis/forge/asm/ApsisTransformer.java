package dev.apsis.forge.asm;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Adds "if (hook(...)) return ...;" to the start of a few methods: entity culling, the particle
 * limiter and the Apsis look for buttons, backgrounds and lists. Each patch is independent and
 * a class is left untouched if its method isn't found, so a miss only disables that feature.
 */
public final class ApsisTransformer implements IClassTransformer {
    private static final String PERF = "dev/apsis/forge/PerfHooks";
    private static final String STYLE = "dev/apsis/forge/StyleHooks";
    private static final String EXTRAS = "dev/apsis/forge/ExtrasForge";
    /** Hook returns an int: -1 = carry on with vanilla, anything else is returned. */
    private static final int INT_OVERRIDE = -1;

    private static final class Patch {
        final String cls, mcp, srg, desc, owner, hook, hookDesc;
        final int[] loads;   // local slots to load (type taken from the hook descriptor)
        final int ret;       // RETURN, IRETURN (false) or ARETURN (null)
        Patch(String cls, String mcp, String srg, String desc, String owner, String hook, String hookDesc, int ret, int... loads) {
            this.cls = cls; this.mcp = mcp; this.srg = srg; this.desc = desc; this.owner = owner;
            this.hook = hook; this.hookDesc = hookDesc; this.ret = ret; this.loads = loads;
        }
    }

    private static final Patch[] PATCHES = {
        //#if MC>=10800
        new Patch("net.minecraft.client.renderer.entity.Render", "shouldRender", "func_177071_a",
            "(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/renderer/culling/ICamera;DDD)Z",
            PERF, "cullEntity", "(Lnet/minecraft/entity/Entity;DDD)Z", Opcodes.IRETURN, 1, 3, 5, 7),
        new Patch("net.minecraft.client.particle.EffectRenderer", "spawnEffectParticle", "func_178927_a",
            "(IDDDDDD[I)Lnet/minecraft/client/particle/EntityFX;",
            PERF, "blockParticle", "(I)Z", Opcodes.ARETURN, 1),
        //#else
        new Patch("net.minecraft.client.renderer.entity.RenderManager", "renderEntityStatic", "func_147936_a", "(Lnet/minecraft/entity/Entity;FZ)Z",
            PERF, "cullEntity", "(Lnet/minecraft/entity/Entity;)Z", Opcodes.IRETURN, 1),
        new Patch("net.minecraft.client.renderer.RenderGlobal", "doSpawnParticle", "func_72726_b",
            "(Ljava/lang/String;DDDDDD)Lnet/minecraft/client/particle/EntityFX;",
            PERF, "blockParticle", "(Ljava/lang/String;)Z", Opcodes.ARETURN, 1),
        //#endif
        new Patch("net.minecraft.client.renderer.entity.RenderManager", "renderDebugBoundingBox", "func_85094_b",
            "(Lnet/minecraft/entity/Entity;DDDFF)V",
            "dev/apsis/forge/HitboxHooks", "draw", "(Lnet/minecraft/entity/Entity;DDDF)Z", Opcodes.RETURN, 1, 2, 4, 6, 9),
        new Patch("net.minecraft.client.gui.GuiButton", "drawButton", "func_146112_a",
            "(Lnet/minecraft/client/Minecraft;II)V",
            STYLE, "drawButton", "(Lnet/minecraft/client/gui/GuiButton;Lnet/minecraft/client/Minecraft;II)Z", Opcodes.RETURN, 0, 1, 2, 3),
        new Patch("net.minecraft.client.gui.GuiScreen", "drawBackground", "func_146278_c", "(I)V",
            STYLE, "background", "(Lnet/minecraft/client/gui/GuiScreen;)Z", Opcodes.RETURN, 0),
        new Patch("net.minecraft.client.gui.GuiSlot", "drawContainerBackground", "drawContainerBackground",
            "(Lnet/minecraft/client/renderer/Tessellator;)V",
            STYLE, "listBackground", "(Lnet/minecraft/client/gui/GuiSlot;)Z", Opcodes.RETURN, 0),
        new Patch("net.minecraft.client.gui.GuiSlot", "overlayBackground", "func_148136_c", "(IIII)V",
            STYLE, "listOverlay", "(Lnet/minecraft/client/gui/GuiSlot;II)Z", Opcodes.RETURN, 0, 1, 2),
        // Scoreboard module draws the sidebar itself.
        //#if MC>=10800
        new Patch("net.minecraft.client.gui.GuiIngame", "renderScoreboard", "func_180475_a",
            "(Lnet/minecraft/scoreboard/ScoreObjective;Lnet/minecraft/client/gui/ScaledResolution;)V",
            EXTRAS, "hideSidebar", "()Z", Opcodes.RETURN),
        //#else
        new Patch("net.minecraft.client.gui.GuiIngame", "func_96136_a", "func_96136_a",
            "(Lnet/minecraft/scoreboard/ScoreObjective;IILnet/minecraft/client/gui/FontRenderer;)V",
            EXTRAS, "hideSidebar", "()Z", Opcodes.RETURN),
        //#endif
        // Item Physics: replaces the floating / spinning transform (returns the copy count).
        //#if MC>=10800
        new Patch("net.minecraft.client.renderer.entity.RenderEntityItem", "func_177077_a", "func_177077_a",
            "(Lnet/minecraft/entity/item/EntityItem;DDDFLnet/minecraft/client/resources/model/IBakedModel;)I",
            EXTRAS, "itemTransform", "(Lnet/minecraft/entity/item/EntityItem;DDDFLnet/minecraft/client/resources/model/IBakedModel;)I",
            INT_OVERRIDE, 1, 2, 4, 6, 8, 9),
        //#else
        new Patch("net.minecraft.client.renderer.entity.RenderItem", "doRender", "func_76986_a",
            "(Lnet/minecraft/entity/item/EntityItem;DDDFF)V",
            EXTRAS, "drawItem", "(Lnet/minecraft/entity/item/EntityItem;DDDF)Z", Opcodes.RETURN, 1, 2, 4, 6, 9),
        //#endif
        // Server TPS: sees each time packet (lets vanilla handle it as usual).
        new Patch("net.minecraft.client.network.NetHandlerPlayClient", "handleTimeUpdate", "func_147285_a",
            "(Lnet/minecraft/network/play/server/S03PacketTimeUpdate;)V",
            "dev/apsis/forge/VisualsForge", "timePacket", "(Lnet/minecraft/network/play/server/S03PacketTimeUpdate;)Z", Opcodes.RETURN, 1),
        // Low Fire: draws the burning overlay itself when on.
        new Patch("net.minecraft.client.renderer.ItemRenderer", "renderFireInFirstPerson", "func_78442_d", "(F)V",
            "dev/apsis/forge/VisualsForge", "lowFire", "(F)Z", Opcodes.RETURN, 1),
    };

    /** Calls inside a method sent to an Apsis hook instead (same arguments). */
    private static final class Redirect {
        final String cls, mcp, srg, desc, targetMcp, targetSrg, targetDesc, owner, hook;
        Redirect(String cls, String mcp, String srg, String desc, String targetMcp, String targetSrg, String targetDesc, String owner, String hook) {
            this.cls = cls; this.mcp = mcp; this.srg = srg; this.desc = desc; this.targetMcp = targetMcp; this.targetSrg = targetSrg;
            this.targetDesc = targetDesc; this.owner = owner; this.hook = hook;
        }
    }

    private static final Redirect[] REDIRECTS = {
        // Chat Tweaks: chat background opacity.
        new Redirect("net.minecraft.client.gui.GuiNewChat", "drawChat", "func_146230_a", "(I)V",
            "drawRect", "func_73734_a", "(IIIII)V", EXTRAS, "chatRect"),
    };

    @Override
    public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null) return null;
        boolean wanted = false;
        for (Patch p : PATCHES) if (p.cls.equals(transformedName)) { wanted = true; break; }
        for (Redirect r : REDIRECTS) if (r.cls.equals(transformedName)) { wanted = true; break; }
        if (!wanted) return bytes;
        try {
            ClassNode cn = new ClassNode();
            new ClassReader(bytes).accept(cn, 0);
            int applied = 0;
            for (Patch p : PATCHES) {
                if (!p.cls.equals(transformedName)) continue;
                boolean done = false;
                for (MethodNode m : cn.methods) {
                    if ((m.name.equals(p.mcp) || m.name.equals(p.srg)) && m.desc.equals(p.desc)) {
                        m.instructions.insert(head(p, m));
                        applied++;
                        done = true;
                        break;
                    }
                }
                if (!done) System.out.println("[Apsis] Patch target not found: " + p.cls + "." + p.mcp + " (feature off)");
            }
            for (Redirect r : REDIRECTS) {
                if (!r.cls.equals(transformedName)) continue;
                int n = 0;
                for (MethodNode m : cn.methods) {
                    if (!(m.name.equals(r.mcp) || m.name.equals(r.srg)) || !m.desc.equals(r.desc)) continue;
                    for (org.objectweb.asm.tree.AbstractInsnNode in : m.instructions.toArray()) {
                        if (!(in instanceof MethodInsnNode)) continue;
                        MethodInsnNode mi = (MethodInsnNode) in;
                        if (mi.getOpcode() == Opcodes.INVOKESTATIC && (mi.name.equals(r.targetMcp) || mi.name.equals(r.targetSrg)) && mi.desc.equals(r.targetDesc)) {
                            mi.owner = r.owner; mi.name = r.hook; mi.itf = false;
                            n++;
                        }
                    }
                }
                if (n > 0) applied++;
                else System.out.println("[Apsis] Redirect target not found: " + r.cls + "." + r.mcp + " (feature off)");
            }
            if (applied == 0) return bytes;
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cn.accept(cw);
            System.out.println("[Apsis] Patched " + transformedName + " (" + applied + ")");
            return cw.toByteArray();
        } catch (Throwable t) {
            System.out.println("[Apsis] Patch of " + transformedName + " failed, leaving vanilla: " + t);
            return bytes;
        }
    }

    private static InsnList head(Patch p, MethodNode m) {
        InsnList l = new InsnList();
        if (p.ret == INT_OVERRIDE) {
            // int r = hook(...); if (r >= 0) return r;   (r kept in a fresh local)
            Type[] args = Type.getArgumentTypes(p.hookDesc);
            for (int i = 0; i < p.loads.length; i++) l.add(new VarInsnNode(args[i].getOpcode(Opcodes.ILOAD), p.loads[i]));
            l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, p.owner, p.hook, p.hookDesc, false));
            int slot = m.maxLocals;
            m.maxLocals += 1;
            l.add(new VarInsnNode(Opcodes.ISTORE, slot));
            l.add(new VarInsnNode(Opcodes.ILOAD, slot));
            LabelNode cont = new LabelNode();
            l.add(new JumpInsnNode(Opcodes.IFLT, cont));
            l.add(new VarInsnNode(Opcodes.ILOAD, slot));
            l.add(new InsnNode(Opcodes.IRETURN));
            l.add(cont);
            l.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
            return l;
        }
        Type[] args = Type.getArgumentTypes(p.hookDesc);
        for (int i = 0; i < p.loads.length; i++) l.add(new VarInsnNode(args[i].getOpcode(Opcodes.ILOAD), p.loads[i]));
        l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, p.owner, p.hook, p.hookDesc, false));
        LabelNode cont = new LabelNode();
        l.add(new JumpInsnNode(Opcodes.IFEQ, cont));
        if (p.ret == Opcodes.IRETURN) l.add(new InsnNode(Opcodes.ICONST_0));
        else if (p.ret == Opcodes.ARETURN) l.add(new InsnNode(Opcodes.ACONST_NULL));
        l.add(new InsnNode(p.ret));
        l.add(cont);
        // Same locals as on entry and an empty stack.
        l.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        return l;
    }
}
