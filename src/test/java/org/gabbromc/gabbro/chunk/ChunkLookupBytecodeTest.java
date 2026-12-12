package org.gabbromc.gabbro.chunk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Locks the pinned server JAR's lookup targets by method descriptor.
 * A changed invoke fails before a server starts.
 */
class ChunkLookupBytecodeTest {
    private static final String PROVIDER = "net/minecraft/server/world/chunk/provider/ChunkProviderServer";
    private static final String WORLD = "net/minecraft/core/world/World";
    private static final String CHUNK_POS = "net/minecraft/core/world/pos/ChunkPos";
    private static final String TILE_POS = "net/minecraft/core/world/pos/TilePosc";
    private static final String CHUNK = "net/minecraft/core/world/chunk/Chunk";

    @Test
    void chunkMapCallsStayOnTheKnownMethods() throws IOException {
        Path jar = Path.of("upstream", "jars", "bta.v8.0.1.server.jar");
        assertTrue(Files.isRegularFile(jar), "pinned server JAR is missing at " + jar.toAbsolutePath());
        List<String> chunkMapOwners = new ArrayList<>();
        boolean fastUtil = false;
        ClassNode provider = null;
        ClassNode world = null;
        ClassNode chunkPos = null;
        try (JarFile archive = new JarFile(jar.toFile())) {
            fastUtil = archive.getEntry("it/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap.class") != null;
            var entries = archive.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".class") || !name.startsWith("net/minecraft/")) {
                    continue;
                }
                byte[] bytes = archive.getInputStream(entry).readAllBytes();
                ClassReader reader = new ClassReader(bytes);
                if (hasChunkMapField(reader)) {
                    chunkMapOwners.add(reader.getClassName());
                }
                if (reader.getClassName().equals(PROVIDER)) {
                    provider = node(reader);
                } else if (reader.getClassName().equals(WORLD)) {
                    world = node(reader);
                } else if (reader.getClassName().equals(CHUNK_POS)) {
                    chunkPos = node(reader);
                }
            }
        }
        assertTrue(fastUtil);
        assertEquals(List.of(PROVIDER), chunkMapOwners);
        assertNotNull(provider);
        assertNotNull(world);
        assertNotNull(chunkPos);
        assertMapTargets(provider);
        assertWorldTargets(world);
        assertChunkCoordinateShift(chunkPos);
    }

    private static void assertMapTargets(ClassNode provider) {
        FieldNode field = field(provider, "chunkMap");
        assertEquals("Ljava/util/Map;", field.desc);
        assertTrue((field.access & Opcodes.ACC_PRIVATE) != 0);
        Map<String, String> counts = new TreeMap<>();
        for (MethodNode method : provider.methods) {
            int get = 0;
            int contains = 0;
            int put = 0;
            int remove = 0;
            int clear = 0;
            int readField = 0;
            int writeField = 0;
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof FieldInsnNode fieldInsn && fieldInsn.name.equals("chunkMap")) {
                    if (fieldInsn.getOpcode() == Opcodes.GETFIELD) {
                        readField++;
                    } else if (fieldInsn.getOpcode() == Opcodes.PUTFIELD) {
                        writeField++;
                    }
                }
                if (!(insn instanceof MethodInsnNode call)
                        || call.getOpcode() != Opcodes.INVOKEINTERFACE
                        || !call.owner.equals("java/util/Map")) {
                    continue;
                }
                String signature = call.name + call.desc;
                if (signature.equals("get(Ljava/lang/Object;)Ljava/lang/Object;")) {
                    get++;
                } else if (signature.equals("containsKey(Ljava/lang/Object;)Z")) {
                    contains++;
                } else if (signature.equals("put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;")) {
                    put++;
                } else if (signature.equals("remove(Ljava/lang/Object;)Ljava/lang/Object;")) {
                    remove++;
                } else if (signature.equals("clear()V")) {
                    clear++;
                } else {
                    counts.merge(method.name + method.desc, "unexpected " + signature, (left, right) -> left + "," + right);
                }
            }
            if (get + contains + put + remove + clear + readField + writeField == 0) {
                continue;
            }
            counts.put(method.name + method.desc, "get=" + get
                    + " contains=" + contains
                    + " put=" + put
                    + " remove=" + remove
                    + " clear=" + clear
                    + " read=" + readField
                    + " write=" + writeField);
        }
        Map<String, String> expected = new TreeMap<>();
        expected.put("<init>(Lnet/minecraft/server/world/WorldServer;Lnet/minecraft/core/world/chunk/ChunkLoader;Lnet/minecraft/core/world/generate/chunk/ChunkGenerator;)V",
                "get=0 contains=0 put=0 remove=0 clear=0 read=0 write=1");
        expected.put("isChunkLoaded(Lnet/minecraft/core/world/pos/ChunkPosc;)Z",
                "get=0 contains=1 put=0 remove=0 clear=0 read=1 write=0");
        expected.put("chunkExists(Lnet/minecraft/core/world/pos/ChunkPosc;)Z",
                "get=0 contains=1 put=0 remove=0 clear=0 read=1 write=0");
        expected.put("dropChunk(Lnet/minecraft/core/world/pos/ChunkPos;)V",
                "get=0 contains=1 put=0 remove=0 clear=0 read=1 write=0");
        expected.put("prepareChunk(Lnet/minecraft/core/world/pos/ChunkPosc;Z)L" + CHUNK + ";",
                "get=1 contains=0 put=1 remove=0 clear=0 read=2 write=0");
        expected.put("regenerateChunk(Lnet/minecraft/core/world/pos/ChunkPosc;)V",
                "get=1 contains=0 put=1 remove=1 clear=0 read=3 write=0");
        expected.put("provideChunk(Lnet/minecraft/core/world/pos/ChunkPosc;Z)L" + CHUNK + ";",
                "get=1 contains=0 put=0 remove=0 clear=0 read=1 write=0");
        expected.put("ensureDecorated(Lnet/minecraft/core/world/pos/ChunkPosc;)V",
                "get=1 contains=1 put=0 remove=0 clear=0 read=2 write=0");
        expected.put("tick()Z",
                "get=1 contains=0 put=0 remove=1 clear=0 read=2 write=0");
        expected.put("unloadAllChunks()V",
                "get=0 contains=0 put=0 remove=0 clear=1 read=1 write=0");
        assertEquals(expected, counts);
    }

    private static void assertWorldTargets(ClassNode world) {
        assertNotNull(method(world, "getChunk", "(L" + TILE_POS + ";)L" + CHUNK + ";"));
        assertNotNull(method(world, "getChunkFromBlockCoords", "(II)L" + CHUNK + ";"));
        MethodNode fromChunk = method(world, "getChunkFromChunkCoords", "(II)L" + CHUNK + ";");
        assertNotNull(fromChunk);
        assertEquals(0, countOpcode(fromChunk, Opcodes.ISHR));
        assertNotNull(method(world, "isChunkLoaded", "(II)Z"));
        assertNotNull(method(world, "isBlockLoaded", "(L" + TILE_POS + ";)Z"));
        MethodNode fromBlock = method(world, "getChunk", "(L" + TILE_POS + ";)L" + CHUNK + ";");
        assertTrue(calls(fromBlock, CHUNK_POS, "<init>", "(L" + TILE_POS + ";)V"));
    }

    private static void assertChunkCoordinateShift(ClassNode chunkPos) {
        MethodNode fromBlock = method(chunkPos, "<init>", "(L" + TILE_POS + ";)V");
        assertNotNull(fromBlock);
        assertEquals(2, countOpcode(fromBlock, Opcodes.ISHR));
        assertTrue(countInt(fromBlock, 4) >= 2);
        assertTrue(calls(fromBlock, CHUNK_POS, "<init>", "(II)V"));
    }

    private static boolean hasChunkMapField(ClassReader reader) {
        boolean[] found = {false};
        reader.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {
            @Override
            public org.objectweb.asm.FieldVisitor visitField(
                    int access, String name, String descriptor, String signature, Object value) {
                if ("chunkMap".equals(name)) {
                    found[0] = true;
                }
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return found[0];
    }

    private static ClassNode node(ClassReader reader) {
        ClassNode node = new ClassNode();
        reader.accept(node, 0);
        return node;
    }

    private static FieldNode field(ClassNode node, String name) {
        for (FieldNode field : node.fields) {
            if (field.name.equals(name)) {
                return field;
            }
        }
        throw new AssertionError("missing field " + name);
    }

    private static MethodNode method(ClassNode node, String name, String descriptor) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor)) {
                return method;
            }
        }
        return null;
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

    private static int countInt(MethodNode method, int value) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof InsnNode && insn.getOpcode() == Opcodes.ICONST_0 + value && value >= 0 && value <= 5) {
                count++;
            } else if (insn instanceof IntInsnNode intInsn && intInsn.operand == value) {
                count++;
            }
        }
        return count;
    }

    private static boolean calls(MethodNode method, String owner, String name, String descriptor) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call
                    && call.owner.equals(owner)
                    && call.name.equals(name)
                    && call.desc.equals(descriptor)) {
                return true;
            }
        }
        return false;
    }
}
