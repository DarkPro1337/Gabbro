package org.gabbromc.gabbro.chunk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;

/**
 * Locks the pinned server JAR's lookup targets. A changed invoke count fails before a server starts.
 */
class ChunkLookupBytecodeTest {
    @Test
    void chunkMapIsPrivateToTheServerProviderAndFastUtilIsShaded() throws IOException {
        Path jar = Path.of("upstream", "jars", "bta.v8.0.1.server.jar");
        assertTrue(Files.isRegularFile(jar), "pinned server JAR is missing at " + jar.toAbsolutePath());
        List<String> chunkMapClasses = new ArrayList<>();
        boolean fastUtil = false;
        boolean provider = false;
        boolean world = false;
        try (JarFile archive = new JarFile(jar.toFile())) {
            var entries = archive.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.equals("it/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap.class")) {
                    fastUtil = true;
                }
                if (!name.endsWith(".class")) {
                    continue;
                }
                byte[] bytes = archive.getInputStream(entry).readAllBytes();
                if (name.equals("net/minecraft/server/world/chunk/provider/ChunkProviderServer.class")) {
                    provider = true;
                    Map<String, Integer> calls = interfaceCalls(bytes, "java/util/Map");
                    assertEquals(5, calls.getOrDefault("get(Ljava/lang/Object;)Ljava/lang/Object;", 0));
                    assertEquals(4, calls.getOrDefault("containsKey(Ljava/lang/Object;)Z", 0));
                    assertEquals(2, calls.getOrDefault("put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", 0));
                    assertEquals(2, calls.getOrDefault("remove(Ljava/lang/Object;)Ljava/lang/Object;", 0));
                    assertEquals(1, calls.getOrDefault("clear()V", 0));
                    assertEquals(0, calls.getOrDefault("keySet()Ljava/util/Set;", 0));
                    assertEquals(0, calls.getOrDefault("entrySet()Ljava/util/Set;", 0));
                    assertEquals(0, calls.getOrDefault("values()Ljava/util/Collection;", 0));
                    assertEquals(Set.of(
                            "get(Ljava/lang/Object;)Ljava/lang/Object;",
                            "containsKey(Ljava/lang/Object;)Z",
                            "put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",
                            "remove(Ljava/lang/Object;)Ljava/lang/Object;",
                            "clear()V"), calls.keySet());
                }
                if (name.equals("net/minecraft/core/world/World.class")) {
                    world = true;
                    String text = new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1);
                    assertTrue(text.contains("getChunk"));
                    assertTrue(text.contains("(Lnet/minecraft/core/world/pos/TilePosc;)Lnet/minecraft/core/world/chunk/Chunk;"));
                    assertTrue(text.contains("getChunkFromChunkCoords"));
                    assertTrue(text.contains("getChunkFromBlockCoords"));
                    assertTrue(text.contains("isChunkLoaded"));
                    assertTrue(text.contains("isBlockLoaded"));
                }
                if (name.startsWith("net/minecraft/") && containsUtf8(bytes, "chunkMap")) {
                    chunkMapClasses.add(name);
                }
            }
        }
        assertTrue(provider);
        assertTrue(world);
        assertTrue(fastUtil);
        assertEquals(List.of("net/minecraft/server/world/chunk/provider/ChunkProviderServer.class"), chunkMapClasses);
    }

    private static boolean containsUtf8(byte[] bytes, String value) {
        byte[] needle = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        outer:
        for (int i = 0; i <= bytes.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (bytes[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static Map<String, Integer> interfaceCalls(byte[] bytes, String owner) throws IOException {
        try (DataInputStream input = new DataInputStream(new java.io.ByteArrayInputStream(bytes))) {
            if (input.readInt() != 0xCAFEBABE) {
                throw new IOException("not a class file");
            }
            input.readUnsignedShort();
            input.readUnsignedShort();
            int count = input.readUnsignedShort();
            Object[] pool = new Object[count];
            for (int index = 1; index < count; index++) {
                int tag = input.readUnsignedByte();
                switch (tag) {
                    case 1 -> pool[index] = input.readUTF();
                    case 7 -> pool[index] = Integer.valueOf(input.readUnsignedShort());
                    case 8, 16, 19, 20 -> input.readUnsignedShort();
                    case 3, 4, 9, 10, 11, 12, 17, 18 -> {
                        int first = input.readUnsignedShort();
                        int second = input.readUnsignedShort();
                        if (tag == 11 || tag == 12 || tag == 9 || tag == 10) {
                            pool[index] = new int[] {tag, first, second};
                        }
                    }
                    case 5, 6 -> {
                        input.readLong();
                        index++;
                    }
                    case 15 -> {
                        input.readUnsignedByte();
                        input.readUnsignedShort();
                    }
                    default -> throw new IOException("unsupported constant pool tag " + tag);
                }
            }
            input.readUnsignedShort();
            input.readUnsignedShort();
            input.readUnsignedShort();
            int interfaces = input.readUnsignedShort();
            for (int i = 0; i < interfaces; i++) {
                input.readUnsignedShort();
            }
            skipMembers(input);
            return countInterfaceCalls(input, pool, owner);
        }
    }

    private static void skipMembers(DataInputStream input) throws IOException {
        int fields = input.readUnsignedShort();
        for (int i = 0; i < fields; i++) {
            input.readUnsignedShort();
            input.readUnsignedShort();
            input.readUnsignedShort();
            skipAttributes(input);
        }
    }

    private static Map<String, Integer> countInterfaceCalls(DataInputStream input, Object[] pool, String owner)
            throws IOException {
        Map<String, Integer> counts = new HashMap<>();
        int methods = input.readUnsignedShort();
        for (int i = 0; i < methods; i++) {
            input.readUnsignedShort();
            input.readUnsignedShort();
            input.readUnsignedShort();
            int attributes = input.readUnsignedShort();
            for (int attribute = 0; attribute < attributes; attribute++) {
                String name = utf(pool, input.readUnsignedShort());
                int length = input.readInt();
                if (!"Code".equals(name)) {
                    input.skipNBytes(length);
                    continue;
                }
                byte[] code = readCode(input);
                int pc = 0;
                while (pc < code.length) {
                    int opcode = code[pc] & 0xFF;
                    if (opcode == 0xB9) {
                        int ref = ((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF);
                        String signature = interfaceSignature(pool, ref, owner);
                        if (signature != null) {
                            counts.merge(signature, 1, Integer::sum);
                        }
                    }
                    pc += instructionLength(code, pc);
                }
            }
        }
        return counts;
    }

    private static byte[] readCode(DataInputStream input) throws IOException {
        input.readUnsignedShort();
        input.readUnsignedShort();
        int length = input.readInt();
        byte[] code = input.readNBytes(length);
        int exceptions = input.readUnsignedShort();
        input.skipNBytes(exceptions * 8L);
        skipAttributes(input);
        return code;
    }

    private static void skipAttributes(DataInputStream input) throws IOException {
        int attributes = input.readUnsignedShort();
        for (int i = 0; i < attributes; i++) {
            input.readUnsignedShort();
            input.skipNBytes(input.readInt());
        }
    }

    private static String interfaceSignature(Object[] pool, int ref, String owner) {
        if (!(pool[ref] instanceof int[] reference) || reference[0] != 11) {
            return null;
        }
        if (!owner.equals(className(pool, reference[1]))) {
            return null;
        }
        if (!(pool[reference[2]] instanceof int[] nameAndType) || nameAndType[0] != 12) {
            return null;
        }
        return utf(pool, nameAndType[1]) + utf(pool, nameAndType[2]);
    }

    private static String className(Object[] pool, int classIndex) {
        Object value = pool[classIndex];
        if (value instanceof Integer nameIndex) {
            return utf(pool, nameIndex);
        }
        return "";
    }

    private static int instructionLength(byte[] code, int pc) {
        int opcode = code[pc] & 0xFF;
        if (opcode == 0xAA) {
            int aligned = (pc + 4) & ~3;
            int low = readInt(code, aligned + 4);
            int high = readInt(code, aligned + 8);
            return aligned + 12 + (high - low + 1) * 4 - pc;
        }
        if (opcode == 0xAB) {
            int aligned = (pc + 4) & ~3;
            int pairs = readInt(code, aligned + 4);
            return aligned + 8 + pairs * 8 - pc;
        }
        if (opcode == 0xC4) {
            int widened = code[pc + 1] & 0xFF;
            return widened == 0x84 ? 6 : 4;
        }
        int extra = EXTRA[opcode];
        if (extra < 0) {
            throw new IllegalStateException("unknown opcode " + opcode + " at " + pc);
        }
        return 1 + extra;
    }

    private static int readInt(byte[] code, int offset) {
        return ((code[offset] & 0xFF) << 24)
                | ((code[offset + 1] & 0xFF) << 16)
                | ((code[offset + 2] & 0xFF) << 8)
                | (code[offset + 3] & 0xFF);
    }

    private static final int[] EXTRA = extraBytes();

    private static int[] extraBytes() {
        int[] extra = new int[256];
        java.util.Arrays.fill(extra, -1);
        int[] one = {
            0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F,
            0x1A, 0x1B, 0x1C, 0x1D, 0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x28, 0x29,
            0x2A, 0x2B, 0x2C, 0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x32, 0x33, 0x34, 0x35, 0x3B, 0x3C, 0x3D, 0x3E,
            0x3F, 0x40, 0x41, 0x42, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48, 0x49, 0x4A, 0x4B, 0x4C, 0x4D, 0x4E,
            0x4F, 0x50, 0x51, 0x52, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59, 0x5A, 0x5B, 0x5C, 0x5D, 0x5E,
            0x5F, 0x60, 0x61, 0x62, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68, 0x69, 0x6A, 0x6B, 0x6C, 0x6D, 0x6E,
            0x6F, 0x70, 0x71, 0x72, 0x73, 0x74, 0x75, 0x76, 0x77, 0x78, 0x79, 0x7A, 0x7B, 0x7C, 0x7D, 0x7E,
            0x7F, 0x80, 0x81, 0x82, 0x83, 0x85, 0x86, 0x87, 0x88, 0x89, 0x8A, 0x8B, 0x8C, 0x8D, 0x8E, 0x8F,
            0x90, 0x91, 0x92, 0x93, 0x94, 0x95, 0x96, 0x97, 0x98, 0xAC, 0xAD, 0xAE, 0xAF, 0xB0, 0xB1, 0xBE,
            0xBF, 0xC2, 0xC3
        };
        for (int opcode : one) {
            extra[opcode] = 0;
        }
        for (int opcode : new int[] {0x10, 0x12, 0x15, 0x16, 0x17, 0x18, 0x19, 0x36, 0x37, 0x38, 0x39, 0x3A, 0xA9, 0xBC}) {
            extra[opcode] = 1;
        }
        for (int opcode : new int[] {
            0x11, 0x13, 0x14, 0x84, 0x99, 0x9A, 0x9B, 0x9C, 0x9D, 0x9E, 0x9F, 0xA0, 0xA1, 0xA2, 0xA3, 0xA4,
            0xA5, 0xA6, 0xA7, 0xA8, 0xB2, 0xB3, 0xB4, 0xB5, 0xB6, 0xB7, 0xB8, 0xBB, 0xBD, 0xC0, 0xC1, 0xC6, 0xC7
        }) {
            extra[opcode] = 2;
        }
        extra[0xC5] = 3;
        extra[0xB9] = 4;
        extra[0xBA] = 4;
        extra[0xC8] = 4;
        extra[0xC9] = 4;
        return extra;
    }

    private static String utf(Object[] pool, int index) {
        Object value = pool[index];
        return value instanceof String text ? text : "";
    }
}
