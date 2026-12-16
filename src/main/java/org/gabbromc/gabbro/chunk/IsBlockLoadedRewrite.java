package org.gabbromc.gabbro.chunk;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Replaces the cancellable inject on {@code World.isBlockLoaded(TilePosc)}.
 * Mixin {@code @Inject} allocates {@code CallbackInfoReturnable} before the handler.
 * A redirect of {@code isChunkLoaded(ChunkPos)} would leave the preceding {@code new ChunkPos}.
 * This rewrite keeps the pinned instruction tail for a provider that is not a
 * {@link LoadedChunkView} and returns before that tail for one that is.
 * A different tail aborts the transform.
 */
public final class IsBlockLoadedRewrite {
    public static final String WORLD = "net/minecraft/core/world/World";
    public static final String METHOD = "isBlockLoaded";
    public static final String DESCRIPTOR = "(Lnet/minecraft/core/world/pos/TilePosc;)Z";
    private static final String CHUNK_PROVIDER = "Lnet/minecraft/core/world/chunk/provider/ChunkProvider;";
    private static final String VIEW = "org/gabbromc/gabbro/chunk/LoadedChunkView";
    private static final String ANSWER = "org/gabbromc/gabbro/chunk/BlockLoadedAnswer";
    private static final String ANSWER_DESCRIPTOR =
            "(Lorg/gabbromc/gabbro/chunk/LoadedChunkView;Lnet/minecraft/core/world/pos/TilePosc;Lnet/minecraft/core/world/WorldSource;)Z";

    private IsBlockLoadedRewrite() {
    }

    public static void apply(ClassNode world) {
        if (world == null || !WORLD.equals(world.name)) {
            throw new IllegalStateException(
                    "loaded-chunk-lookup expected " + WORLD + " and found "
                            + (world == null ? "nothing" : world.name)
                            + ". The lookup was not applied.");
        }
        if (!hasChunkProvider(world)) {
            throw new IllegalStateException(
                    "World.chunkProvider is missing or has a different descriptor. "
                            + "loaded-chunk-lookup was not applied.");
        }
        MethodNode method = method(world);
        if (method == null) {
            throw new IllegalStateException(
                    "World.isBlockLoaded(TilePosc) is missing. loaded-chunk-lookup was not applied.");
        }
        requireOriginal(method);
        LabelNode resume = new LabelNode();
        InsnList prefix = new InsnList();
        prefix.add(new VarInsnNode(Opcodes.ALOAD, 0));
        prefix.add(new FieldInsnNode(Opcodes.GETFIELD, WORLD, "chunkProvider", CHUNK_PROVIDER));
        prefix.add(new TypeInsnNode(Opcodes.INSTANCEOF, VIEW));
        prefix.add(new JumpInsnNode(Opcodes.IFEQ, resume));
        prefix.add(new VarInsnNode(Opcodes.ALOAD, 0));
        prefix.add(new FieldInsnNode(Opcodes.GETFIELD, WORLD, "chunkProvider", CHUNK_PROVIDER));
        prefix.add(new TypeInsnNode(Opcodes.CHECKCAST, VIEW));
        prefix.add(new VarInsnNode(Opcodes.ALOAD, 1));
        prefix.add(new VarInsnNode(Opcodes.ALOAD, 0));
        prefix.add(new MethodInsnNode(Opcodes.INVOKESTATIC, ANSWER, "fromView", ANSWER_DESCRIPTOR, false));
        prefix.add(new InsnNode(Opcodes.IRETURN));
        prefix.add(resume);
        prefix.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        method.instructions.insert(prefix);
        if (method.maxStack < 3) {
            method.maxStack = 3;
        }
        if (method.maxLocals < 2) {
            method.maxLocals = 2;
        }
    }

    private static boolean hasChunkProvider(ClassNode world) {
        for (FieldNode field : world.fields) {
            if ("chunkProvider".equals(field.name) && CHUNK_PROVIDER.equals(field.desc)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode method(ClassNode world) {
        for (MethodNode method : world.methods) {
            if (METHOD.equals(method.name) && DESCRIPTOR.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }

    private static void requireOriginal(MethodNode method) {
        List<AbstractInsnNode> code = executable(method);
        if (code.size() != 13
                || !var(code.get(0), Opcodes.ALOAD, 1)
                || !var(code.get(1), Opcodes.ALOAD, 0)
                || !invoke(code.get(2), Opcodes.INVOKEINTERFACE, "net/minecraft/core/world/pos/TilePosc", "inBounds",
                        "(Lnet/minecraft/core/world/WorldSource;)Z")
                || code.get(3).getOpcode() != Opcodes.IFNE
                || code.get(4).getOpcode() != Opcodes.ICONST_0
                || code.get(5).getOpcode() != Opcodes.IRETURN
                || !var(code.get(6), Opcodes.ALOAD, 0)
                || !type(code.get(7), Opcodes.NEW, "net/minecraft/core/world/pos/ChunkPos")
                || code.get(8).getOpcode() != Opcodes.DUP
                || !var(code.get(9), Opcodes.ALOAD, 1)
                || !invoke(code.get(10), Opcodes.INVOKESPECIAL, "net/minecraft/core/world/pos/ChunkPos", "<init>",
                        "(Lnet/minecraft/core/world/pos/TilePosc;)V")
                || !invoke(code.get(11), Opcodes.INVOKEVIRTUAL, WORLD, "isChunkLoaded",
                        "(Lnet/minecraft/core/world/pos/ChunkPosc;)Z")
                || code.get(12).getOpcode() != Opcodes.IRETURN) {
            throw new IllegalStateException(
                    "World.isBlockLoaded(TilePosc) does not match the locked BTA 8.0.1 instruction shape. "
                            + "loaded-chunk-lookup was not applied.");
        }
    }

    public static List<AbstractInsnNode> executable(MethodNode method) {
        List<AbstractInsnNode> code = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) {
            if (insn.getOpcode() >= 0) {
                code.add(insn);
            }
        }
        return code;
    }

    private static boolean var(AbstractInsnNode insn, int opcode, int index) {
        return insn instanceof VarInsnNode varInsn && varInsn.getOpcode() == opcode && varInsn.var == index;
    }

    private static boolean type(AbstractInsnNode insn, int opcode, String type) {
        return insn instanceof TypeInsnNode typeInsn && typeInsn.getOpcode() == opcode && type.equals(typeInsn.desc);
    }

    private static boolean invoke(AbstractInsnNode insn, int opcode, String owner, String name, String descriptor) {
        return insn instanceof MethodInsnNode call
                && call.getOpcode() == opcode
                && call.owner.equals(owner)
                && call.name.equals(name)
                && call.desc.equals(descriptor);
    }
}
