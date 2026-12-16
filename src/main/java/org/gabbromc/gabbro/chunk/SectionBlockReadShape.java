package org.gabbromc.gabbro.chunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Locks {@code Chunk.getBlockId(ChunkTilePosc)} before and after the section-block-read overwrite.
 * A mismatched original method aborts startup instead of replacing an unknown body.
 */
public final class SectionBlockReadShape {
    public static final String METHOD = "getBlockId";
    public static final String DESCRIPTOR = "(Lnet/minecraft/core/world/pos/ChunkTilePosc;)I";

    /**
     * Executable instructions of the pinned BTA 8.0.1 method.
     * The early return is out of bounds. The fall-through allocates {@code ChunkSectionTilePos}.
     */
    public static final String ORIGINAL = """
            ALOAD 1
            INVOKEINTERFACE net/minecraft/core/world/pos/ChunkTilePosc.inBounds()Z
            IFNE 5
            ICONST_0
            IRETURN
            ALOAD 0
            ALOAD 1
            INVOKEVIRTUAL net/minecraft/core/world/chunk/Chunk.getSection(Lnet/minecraft/core/world/pos/ChunkTilePosc;)Lnet/minecraft/core/world/chunk/ChunkSection;
            NEW net/minecraft/core/world/pos/ChunkSectionTilePos
            DUP
            ALOAD 1
            INVOKESPECIAL net/minecraft/core/world/pos/ChunkSectionTilePos.<init>(Lnet/minecraft/core/world/pos/ChunkTilePosc;)V
            INVOKEVIRTUAL net/minecraft/core/world/chunk/ChunkSection.getBlockId(Lnet/minecraft/core/world/pos/ChunkSectionTilePosc;)I
            IRETURN""";

    private SectionBlockReadShape() {
    }

    public static void requireOriginal(ClassNode owner) {
        String actual = describe(method(owner));
        if (!actual.equals(ORIGINAL)) {
            throw new IllegalStateException("Chunk.getBlockId(ChunkTilePosc) no longer matches the pinned shape:\n" + actual);
        }
    }

    public static void requireTransformed(ClassNode owner) {
        String problems = transformedProblems(method(owner));
        if (!problems.isEmpty()) {
            throw new IllegalStateException(problems);
        }
    }

    public static void requireReader(ClassNode reader) {
        String dispatch = readerProblems(method(reader, "blockId",
                "(Lnet/minecraft/core/world/chunk/Chunk;Lnet/minecraft/core/world/pos/ChunkTilePosc;)I"));
        String section = readerProblems(method(reader, "blockId",
                "(Lnet/minecraft/core/world/chunk/ChunkSection;III)I"));
        String problems = (dispatch + "\n" + section).trim();
        if (!problems.isEmpty()) {
            throw new IllegalStateException(problems);
        }
        String sectionBody = describe(method(reader, "blockId",
                "(Lnet/minecraft/core/world/chunk/ChunkSection;III)I"));
        if (!sectionBody.contains("SIPUSH 16383") || !sectionBody.contains("IAND") || !sectionBody.contains("SALOAD")) {
            throw new IllegalStateException("section block load does not mask the short:\n" + sectionBody);
        }
        if (!sectionBody.contains("GETFIELD net/minecraft/core/world/chunk/ChunkSection.blocks[S")) {
            throw new IllegalStateException("section block load does not read the blocks array:\n" + sectionBody);
        }
        String localCall = "INVOKESTATIC org/gabbromc/gabbro/chunk/SectionBlockRead.local(I)I";
        int firstLocal = sectionBody.indexOf(localCall);
        int secondLocal = firstLocal < 0 ? -1 : sectionBody.indexOf(localCall, firstLocal + localCall.length());
        int thirdLocal = secondLocal < 0 ? -1 : sectionBody.indexOf(localCall, secondLocal + localCall.length());
        int indexCall = sectionBody.indexOf("INVOKESTATIC org/gabbromc/gabbro/chunk/SectionBlockRead.index(III)I");
        int loadX = sectionBody.indexOf("ILOAD 1");
        int loadY = sectionBody.indexOf("ILOAD 2");
        int loadZ = sectionBody.indexOf("ILOAD 3");
        if (firstLocal < 0 || secondLocal < 0 || thirdLocal < 0 || indexCall < 0
                || !(loadX < firstLocal && firstLocal < loadY && loadY < secondLocal
                && secondLocal < loadZ && loadZ < thirdLocal && thirdLocal < indexCall)) {
            throw new IllegalStateException("section block load does not mask x, y, then z before indexing:\n" + sectionBody);
        }
        String localBody = describe(method(reader, "local", "(I)I"));
        if (!localBody.equals("ILOAD 0\nBIPUSH 15\nIAND\nIRETURN")) {
            throw new IllegalStateException("local coordinate mask is not the low four bits:\n" + localBody);
        }
        String indexBody = describe(method(reader, "index", "(III)I"));
        if (indexBody.contains("NEW ") || !indexBody.contains("IMUL") || !indexBody.contains("IADD")) {
            throw new IllegalStateException("block index is not the multiply-add:\n" + indexBody);
        }
        String dispatchBody = describe(method(reader, "blockId",
                "(Lnet/minecraft/core/world/chunk/Chunk;Lnet/minecraft/core/world/pos/ChunkTilePosc;)I"));
        int bounds = dispatchBody.indexOf("ChunkTilePosc.inBounds()Z");
        int sectionCall = dispatchBody.indexOf(".getSection(Lnet/minecraft/core/world/pos/ChunkTilePosc;)");
        int x = dispatchBody.indexOf("ChunkTilePosc.x()I");
        int y = dispatchBody.indexOf("ChunkTilePosc.y()I");
        int z = dispatchBody.indexOf("ChunkTilePosc.z()I");
        if (bounds < 0 || sectionCall < 0 || x < 0 || y < 0 || z < 0
                || !(bounds < sectionCall && sectionCall < x && x < y && y < z)) {
            throw new IllegalStateException("section block dispatch changed its call order:\n" + dispatchBody);
        }
    }

    public static String describeBlockId(ClassNode owner) {
        return describe(method(owner));
    }

    public static String describe(MethodNode method) {
        List<AbstractInsnNode> executable = executable(method);
        Map<LabelNode, Integer> targets = targets(method);
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < executable.size(); index++) {
            if (index > 0) {
                text.append('\n');
            }
            text.append(format(executable.get(index), targets));
        }
        return text.toString();
    }

    public static String transformedProblems(MethodNode method) {
        String described = describe(method);
        StringBuilder problems = new StringBuilder();
        if (described.contains("\nNEW ") || described.startsWith("NEW ")) {
            problems.append("transformed getBlockId still allocates\n");
        }
        if (described.contains("CallbackInfo")) {
            problems.append("transformed getBlockId allocates a callback\n");
        }
        if (described.contains("valueOf")) {
            problems.append("transformed getBlockId boxes a value\n");
        }
        if (!described.contains("INVOKESTATIC org/gabbromc/gabbro/chunk/SectionBlockRead.blockId(Lnet/minecraft/core/world/chunk/Chunk;Lnet/minecraft/core/world/pos/ChunkTilePosc;)I")) {
            problems.append("transformed getBlockId does not call SectionBlockRead\n");
        }
        if (described.contains("ChunkSectionTilePos")) {
            problems.append("transformed getBlockId still mentions ChunkSectionTilePos\n");
        }
        return problems.toString().trim();
    }

    private static String readerProblems(MethodNode method) {
        String described = describe(method);
        StringBuilder problems = new StringBuilder();
        if (described.contains("\nNEW ") || described.startsWith("NEW ")) {
            problems.append(method.name).append(method.desc).append(" allocates\n");
        }
        if (described.contains("CallbackInfo") || described.contains("valueOf") || described.contains("ChunkSectionTilePos")) {
            problems.append(method.name).append(method.desc).append(" introduces a position, callback, or box\n");
        }
        return problems.toString();
    }

    private static MethodNode method(ClassNode owner) {
        return method(owner, METHOD, DESCRIPTOR);
    }

    private static MethodNode method(ClassNode owner, String name, String descriptor) {
        for (MethodNode method : owner.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor)) {
                return method;
            }
        }
        throw new IllegalStateException(owner.name + "." + name + descriptor + " is missing");
    }

    private static List<AbstractInsnNode> executable(MethodNode method) {
        List<AbstractInsnNode> executable = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) {
            if (insn.getOpcode() >= 0) {
                executable.add(insn);
            }
        }
        return executable;
    }

    private static Map<LabelNode, Integer> targets(MethodNode method) {
        Map<LabelNode, Integer> targets = new HashMap<>();
        int next = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof LabelNode label) {
                targets.put(label, next);
            } else if (insn.getOpcode() >= 0) {
                next++;
            }
        }
        return targets;
    }

    private static String format(AbstractInsnNode insn, Map<LabelNode, Integer> targets) {
        String name = opcode(insn.getOpcode());
        if (insn instanceof MethodInsnNode call) {
            return name + " " + call.owner + "." + call.name + call.desc;
        }
        if (insn instanceof FieldInsnNode field) {
            return name + " " + field.owner + "." + field.name + field.desc;
        }
        if (insn instanceof TypeInsnNode type) {
            return name + " " + type.desc;
        }
        if (insn instanceof VarInsnNode variable) {
            return name + " " + variable.var;
        }
        if (insn instanceof JumpInsnNode jump) {
            Integer target = targets.get(jump.label);
            return name + " " + (target == null ? "?" : target);
        }
        if (insn instanceof IntInsnNode value) {
            return name + " " + value.operand;
        }
        if (insn instanceof LdcInsnNode ldc) {
            return name + " " + ldc.cst;
        }
        if (insn instanceof InsnNode) {
            return name;
        }
        return name;
    }

    private static String opcode(int opcode) {
        return switch (opcode) {
            case Opcodes.NOP -> "NOP";
            case Opcodes.ACONST_NULL -> "ACONST_NULL";
            case Opcodes.ICONST_M1 -> "ICONST_M1";
            case Opcodes.ICONST_0 -> "ICONST_0";
            case Opcodes.ICONST_1 -> "ICONST_1";
            case Opcodes.ICONST_2 -> "ICONST_2";
            case Opcodes.ICONST_3 -> "ICONST_3";
            case Opcodes.ICONST_4 -> "ICONST_4";
            case Opcodes.ICONST_5 -> "ICONST_5";
            case Opcodes.BIPUSH -> "BIPUSH";
            case Opcodes.SIPUSH -> "SIPUSH";
            case Opcodes.LDC -> "LDC";
            case Opcodes.ILOAD -> "ILOAD";
            case Opcodes.ALOAD -> "ALOAD";
            case Opcodes.IALOAD -> "IALOAD";
            case Opcodes.SALOAD -> "SALOAD";
            case Opcodes.ISTORE -> "ISTORE";
            case Opcodes.ASTORE -> "ASTORE";
            case Opcodes.IASTORE -> "IASTORE";
            case Opcodes.SASTORE -> "SASTORE";
            case Opcodes.POP -> "POP";
            case Opcodes.DUP -> "DUP";
            case Opcodes.IADD -> "IADD";
            case Opcodes.ISUB -> "ISUB";
            case Opcodes.IMUL -> "IMUL";
            case Opcodes.IDIV -> "IDIV";
            case Opcodes.IREM -> "IREM";
            case Opcodes.ISHL -> "ISHL";
            case Opcodes.ISHR -> "ISHR";
            case Opcodes.IUSHR -> "IUSHR";
            case Opcodes.IAND -> "IAND";
            case Opcodes.IOR -> "IOR";
            case Opcodes.IXOR -> "IXOR";
            case Opcodes.I2S -> "I2S";
            case Opcodes.IFEQ -> "IFEQ";
            case Opcodes.IFNE -> "IFNE";
            case Opcodes.IFLT -> "IFLT";
            case Opcodes.IFGE -> "IFGE";
            case Opcodes.IFGT -> "IFGT";
            case Opcodes.IFLE -> "IFLE";
            case Opcodes.IF_ICMPEQ -> "IF_ICMPEQ";
            case Opcodes.IF_ICMPNE -> "IF_ICMPNE";
            case Opcodes.IF_ICMPLT -> "IF_ICMPLT";
            case Opcodes.IF_ICMPGE -> "IF_ICMPGE";
            case Opcodes.IF_ICMPGT -> "IF_ICMPGT";
            case Opcodes.IF_ICMPLE -> "IF_ICMPLE";
            case Opcodes.IF_ACMPEQ -> "IF_ACMPEQ";
            case Opcodes.IF_ACMPNE -> "IF_ACMPNE";
            case Opcodes.IFNULL -> "IFNULL";
            case Opcodes.IFNONNULL -> "IFNONNULL";
            case Opcodes.GOTO -> "GOTO";
            case Opcodes.IRETURN -> "IRETURN";
            case Opcodes.ARETURN -> "ARETURN";
            case Opcodes.RETURN -> "RETURN";
            case Opcodes.GETSTATIC -> "GETSTATIC";
            case Opcodes.PUTSTATIC -> "PUTSTATIC";
            case Opcodes.GETFIELD -> "GETFIELD";
            case Opcodes.PUTFIELD -> "PUTFIELD";
            case Opcodes.INVOKEVIRTUAL -> "INVOKEVIRTUAL";
            case Opcodes.INVOKESPECIAL -> "INVOKESPECIAL";
            case Opcodes.INVOKESTATIC -> "INVOKESTATIC";
            case Opcodes.INVOKEINTERFACE -> "INVOKEINTERFACE";
            case Opcodes.NEW -> "NEW";
            case Opcodes.NEWARRAY -> "NEWARRAY";
            case Opcodes.ANEWARRAY -> "ANEWARRAY";
            case Opcodes.ARRAYLENGTH -> "ARRAYLENGTH";
            case Opcodes.ATHROW -> "ATHROW";
            case Opcodes.CHECKCAST -> "CHECKCAST";
            case Opcodes.INSTANCEOF -> "INSTANCEOF";
            default -> "OP_" + opcode;
        };
    }
}
