package org.gabbromc.gabbro.chunk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Locks the pinned server methods and the compiled forwarder.
 * Flag off is this JAR. Flag on is the mixin class, which the plugin copies over the original method.
 */
class SectionBlockReadBytecodeTest {
    private static final String CHUNK = "net/minecraft/core/world/chunk/Chunk";
    private static final String SECTION = "net/minecraft/core/world/chunk/ChunkSection";
    private static final String SECTION_POS = "net/minecraft/core/world/pos/ChunkSectionTilePos";
    private static final String CHUNK_POS = "net/minecraft/core/world/pos/ChunkTilePos";
    private static final String WORLD = "net/minecraft/core/world/World";

    @Test
    void pinnedBlockReadsKeepTheirDescriptorsAndAllocations() throws IOException {
        ClassNode chunk = loadJar(CHUNK);
        ClassNode section = loadJar(SECTION);
        ClassNode sectionPos = loadJar(SECTION_POS);
        ClassNode chunkPos = loadJar(CHUNK_POS);
        ClassNode world = loadJar(WORLD);

        MethodNode blockId = method(chunk, "getBlockId", SectionBlockReadShape.DESCRIPTOR);
        assertEquals(SectionBlockReadShape.ORIGINAL, SectionBlockReadShape.describe(blockId));
        assertEquals(1, countNew(blockId, SECTION_POS));

        MethodNode blockID = method(chunk, "getBlockID", "(III)I");
        assertEquals(1, countNew(blockID, "net/minecraft/core/world/pos/ChunkTilePos"));
        assertEquals(0, countNew(blockID, SECTION_POS));
        assertTrue(calls(blockID, CHUNK, "getBlockId", SectionBlockReadShape.DESCRIPTOR));

        MethodNode chunkIndex = method(chunk, "makeBlockIndex", "(III)I");
        assertEquals(0, countNew(chunkIndex, SECTION_POS));
        MethodNode sectionIndex = method(section, "makeBlockIndex", "(III)I");
        assertEquals(1, countNew(sectionIndex, SECTION_POS));

        MethodNode sectionRead = method(section, "getBlockId", "(Lnet/minecraft/core/world/pos/ChunkSectionTilePosc;)I");
        assertEquals(0, countNew(sectionRead, SECTION_POS));
        assertTrue(countOperand(sectionRead, 16383) >= 1);
        assertTrue(countOpcode(sectionRead, Opcodes.SALOAD) == 1);
        assertTrue(countOpcode(sectionRead, Opcodes.IAND) >= 1);

        MethodNode constructor = method(sectionPos, "<init>", "(III)V");
        assertEquals(3, countCalls(constructor, "java/lang/Integer", "remainderUnsigned", "(II)I"));
        assertTrue(countOperand(constructor, 16) >= 3);
        MethodNode fromChunk = method(sectionPos, "<init>", "(Lnet/minecraft/core/world/pos/ChunkTilePosc;)V");
        assertTrue(calls(fromChunk, SECTION_POS, "<init>", "(III)V"));

        MethodNode inBounds = method(chunkPos, "inBounds", "()Z");
        assertTrue(countOperand(inBounds, 256) >= 1);
        assertTrue(countOperand(inBounds, 16) >= 1);
        MethodNode sectionIndexOf = method(chunkPos, "getSectionIndex", "()I");
        assertTrue(countOpcode(sectionIndexOf, Opcodes.IDIV) == 1);
        assertTrue(countOperand(sectionIndexOf, 16) >= 1);

        MethodNode ticks = method(world, "updateBlocksAndPlayCaveSounds", "()V");
        assertEquals(3, countInteger(ticks, 1013904223));
        assertEquals(1, countCalls(ticks, CHUNK, "getBlockId", SectionBlockReadShape.DESCRIPTOR));
        assertEquals(1, countCalls(ticks, CHUNK, "getBlockID", "(III)I"));
        assertFalse(describe(ticks).contains("SectionBlockRead"));
        assertTrue(countOpcode(ticks, Opcodes.IMUL) >= 3);
    }

    @Test
    void compiledForwarderRemovesTheSectionPosition() throws IOException {
        ClassNode mixin = loadClass("build/classes/java/main/org/gabbromc/gabbro/mixin/ChunkSectionBlockReadMixin.class");
        ClassNode reader = loadClass("build/classes/java/main/org/gabbromc/gabbro/chunk/SectionBlockRead.class");
        SectionBlockReadShape.requireTransformed(mixin);
        SectionBlockReadShape.requireReader(reader);
        String forwarder = SectionBlockReadShape.describeBlockId(mixin);
        assertFalse(forwarder.contains("NEW "));
        assertFalse(forwarder.contains("CallbackInfo"));
        assertFalse(forwarder.contains("valueOf"));
        String dispatch = SectionBlockReadShape.describe(method(
                reader,
                "blockId",
                "(Lnet/minecraft/core/world/chunk/Chunk;Lnet/minecraft/core/world/pos/ChunkTilePosc;)I"));
        int bounds = dispatch.indexOf("inBounds");
        int section = dispatch.indexOf("getSection");
        int x = dispatch.indexOf(".x()I");
        int y = dispatch.indexOf(".y()I");
        int z = dispatch.indexOf(".z()I");
        assertTrue(bounds < section && section < x && x < y && y < z, dispatch);
    }

    private static ClassNode loadJar(String internalName) throws IOException {
        Path jar = Path.of("upstream", "jars", "bta.v8.0.1.server.jar");
        assertTrue(Files.isRegularFile(jar), "pinned server JAR is missing at " + jar.toAbsolutePath());
        try (JarFile archive = new JarFile(jar.toFile());
                InputStream input = archive.getInputStream(archive.getJarEntry(internalName + ".class"))) {
            ClassNode node = new ClassNode();
            new ClassReader(input).accept(node, 0);
            return node;
        }
    }

    private static ClassNode loadClass(String path) throws IOException {
        Path file = Path.of(path);
        assertTrue(Files.isRegularFile(file), "compiled class is missing at " + file.toAbsolutePath());
        ClassNode node = new ClassNode();
        new ClassReader(Files.readAllBytes(file)).accept(node, 0);
        return node;
    }

    private static MethodNode method(ClassNode node, String name, String descriptor) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor)) {
                return method;
            }
        }
        throw new AssertionError("missing " + node.name + "." + name + descriptor);
    }

    private static int countNew(MethodNode method, String owner) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof TypeInsnNode type && type.getOpcode() == Opcodes.NEW && type.desc.equals(owner)) {
                count++;
            }
        }
        return count;
    }

    private static int countOpcode(MethodNode method, int opcode) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn.getOpcode() == opcode) {
                count++;
            }
        }
        return count;
    }

    private static int countOperand(MethodNode method, int operand) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof IntInsnNode value && value.operand == operand) {
                count++;
            }
        }
        return count;
    }

    private static int countInteger(MethodNode method, int value) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof LdcInsnNode ldc && Integer.valueOf(value).equals(ldc.cst)) {
                count++;
            }
        }
        return count;
    }

    private static int countCalls(MethodNode method, String owner, String name, String descriptor) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call
                    && call.owner.equals(owner)
                    && call.name.equals(name)
                    && call.desc.equals(descriptor)) {
                count++;
            }
        }
        return count;
    }

    private static boolean calls(MethodNode method, String owner, String name, String descriptor) {
        return countCalls(method, owner, name, descriptor) > 0;
    }

    private static String describe(MethodNode method) {
        return SectionBlockReadShape.describe(method);
    }
}
