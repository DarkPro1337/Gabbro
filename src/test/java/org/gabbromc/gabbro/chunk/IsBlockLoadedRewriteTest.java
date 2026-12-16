package org.gabbromc.gabbro.chunk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.gabbromc.gabbro.LoadedChunkLookupFlag;
import org.gabbromc.gabbro.differential.IsBlockLoadedCase;
import org.gabbromc.gabbro.harness.differential.DifferentialRunner;
import org.gabbromc.gabbro.harness.differential.Verdict;
import org.gabbromc.gabbro.mixin.GabbroMixinPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

class IsBlockLoadedRewriteTest {
    private static final String WORLD = "net/minecraft/core/world/World";

    @AfterEach
    void resetFlag() {
        LoadedChunkLookupFlag.resetForTests();
        System.clearProperty(LoadedChunkLookupFlag.PROPERTY);
    }

    @Test
    void rewriteRemovesTheCallbackAndKeepsTheOriginalTail() throws IOException {
        ClassNode world = world();
        MethodNode original = method(world, IsBlockLoadedRewrite.METHOD, IsBlockLoadedRewrite.DESCRIPTOR);
        List<String> before = names(IsBlockLoadedRewrite.executable(original));
        String getChunkBefore = names(IsBlockLoadedRewrite.executable(
                method(world, "getChunk", "(Lnet/minecraft/core/world/pos/TilePosc;)Lnet/minecraft/core/world/chunk/Chunk;"))).toString();
        String loadedBefore = names(IsBlockLoadedRewrite.executable(method(world, "isChunkLoaded", "(II)Z"))).toString();

        ClassNode rewritten = new ClassNode();
        world.accept(rewritten);
        IsBlockLoadedRewrite.apply(rewritten);

        MethodNode method = method(rewritten, IsBlockLoadedRewrite.METHOD, IsBlockLoadedRewrite.DESCRIPTOR);
        List<AbstractInsnNode> code = IsBlockLoadedRewrite.executable(method);
        assertEquals(before.size() + 11, code.size());
        assertEquals(before, names(code.subList(11, code.size())));
        assertEquals(getChunkBefore, names(IsBlockLoadedRewrite.executable(
                method(rewritten, "getChunk", "(Lnet/minecraft/core/world/pos/TilePosc;)Lnet/minecraft/core/world/chunk/Chunk;"))).toString());
        assertEquals(loadedBefore, names(IsBlockLoadedRewrite.executable(
                method(rewritten, "isChunkLoaded", "(II)Z"))).toString());
        assertEquals(0, countType(code, "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable"));
        assertEquals(0, countOwner(code, "java/lang/Boolean"));
        int chunkPos = countType(code, "net/minecraft/core/world/pos/ChunkPos");
        assertEquals(1, chunkPos);
        assertTrue(code.get(9) instanceof MethodInsnNode call
                && call.getOpcode() == Opcodes.INVOKESTATIC
                && call.owner.equals("org/gabbromc/gabbro/chunk/BlockLoadedAnswer")
                && call.name.equals("fromView"));
        assertEquals(Opcodes.IRETURN, code.get(10).getOpcode());
        for (int index = 0; index <= 10; index++) {
            assertFalse(code.get(index) instanceof TypeInsnNode type && type.getOpcode() == Opcodes.NEW);
            if (code.get(index) instanceof MethodInsnNode invoke) {
                assertFalse("isChunkLoaded".equals(invoke.name));
            }
        }
        assertTrue(countOwner(code.subList(11, code.size()), "net/minecraft/core/world/pos/ChunkPos") >= 1);
        assertTrue(names(code.subList(11, code.size())).contains("isChunkLoaded"));

        MethodNode answer = method(node(BlockLoadedAnswer.class.getName()), "fromView",
                "(Lorg/gabbromc/gabbro/chunk/LoadedChunkView;Lnet/minecraft/core/world/pos/TilePosc;Lnet/minecraft/core/world/WorldSource;)Z");
        List<AbstractInsnNode> answerCode = IsBlockLoadedRewrite.executable(answer);
        assertEquals(0, countType(answerCode, "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable"));
        assertEquals(0, countType(answerCode, "net/minecraft/core/world/pos/ChunkPos"));
        assertEquals(0, countOwner(answerCode, "java/lang/Boolean"));
        assertTrue(names(answerCode).contains("inBounds"));
        assertTrue(names(answerCode).contains("blockToChunk"));
        assertTrue(names(answerCode).contains("gabbro$isLoaded"));
    }

    @Test
    void mismatchedShapeAbortsTheRewrite() throws IOException {
        ClassNode world = world();
        MethodNode method = method(world, IsBlockLoadedRewrite.METHOD, IsBlockLoadedRewrite.DESCRIPTOR);
        method.instructions.add(new InsnNode(Opcodes.NOP));
        IllegalStateException rejected = assertThrows(IllegalStateException.class, () -> IsBlockLoadedRewrite.apply(world));
        assertTrue(rejected.getMessage().contains("locked"));
        assertTrue(rejected.getMessage().contains("was not applied"));
    }

    @Test
    void flagOffLeavesTheWorldMixinUnselected() {
        GabbroMixinPlugin plugin = new GabbroMixinPlugin();
        plugin.onLoad("org.gabbromc.gabbro.mixin");
        assertFalse(plugin.shouldApplyMixin(WORLD.replace('/', '.'), "org.gabbromc.gabbro.mixin.WorldChunkLookupMixin"));
        assertFalse(plugin.shouldApplyMixin(
                "net.minecraft.server.world.chunk.provider.ChunkProviderServer",
                "org.gabbromc.gabbro.mixin.ChunkProviderServerMixin"));
        assertFalse(LoadedChunkLookupFlag.enabled());
    }

    @Test
    void flagOnSelectsBothLookupMixins() {
        System.setProperty(LoadedChunkLookupFlag.PROPERTY, "true");
        GabbroMixinPlugin plugin = new GabbroMixinPlugin();
        plugin.onLoad("org.gabbromc.gabbro.mixin");
        assertTrue(plugin.shouldApplyMixin(WORLD.replace('/', '.'), "org.gabbromc.gabbro.mixin.WorldChunkLookupMixin"));
        assertTrue(plugin.shouldApplyMixin(
                "net.minecraft.server.world.chunk.provider.ChunkProviderServer",
                "org.gabbromc.gabbro.mixin.ChunkProviderServerMixin"));
        assertTrue(LoadedChunkLookupFlag.enabled());
    }

    @Test
    void differentialCaseAgreesWithTheLiteralAnswers() throws IOException {
        Path report = Files.createTempDirectory("loaded-chunk-is-block-loaded");
        Verdict verdict = DifferentialRunner.run(
                IsBlockLoadedCase.definition(), IsBlockLoadedCase.source(), report);
        assertEquals(Verdict.Status.PASSED, verdict.status, verdict.detail);
    }

    @Test
    void otherLookupHandlersStayOnTheCallbackInject() throws IOException {
        ClassNode mixin = node("org.gabbromc.gabbro.mixin.WorldChunkLookupMixin");
        assertNull(method(mixin, "gabbro$isBlockLoaded",
                "(Lnet/minecraft/core/world/pos/TilePosc;Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V"));
        assertNotNull(method(mixin, "gabbro$getChunkFromBlock",
                "(Lnet/minecraft/core/world/pos/TilePosc;Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V"));
        assertNotNull(method(mixin, "gabbro$getChunkFromBlockCoords",
                "(IILorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V"));
        assertNotNull(method(mixin, "gabbro$getChunkFromChunkCoords",
                "(IILorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V"));
        assertNotNull(method(mixin, "gabbro$isChunkLoaded",
                "(IILorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V"));
    }

    private static ClassNode world() throws IOException {
        Path jar = Path.of("upstream", "jars", "bta.v8.0.1.server.jar");
        assertTrue(Files.isRegularFile(jar), "pinned server JAR is missing at " + jar.toAbsolutePath());
        try (var archive = new java.util.jar.JarFile(jar.toFile())) {
            var entry = archive.getEntry(WORLD + ".class");
            assertNotNull(entry);
            ClassReader reader = new ClassReader(archive.getInputStream(entry).readAllBytes());
            ClassNode node = new ClassNode();
            reader.accept(node, 0);
            return node;
        }
    }

    private static ClassNode node(String binaryName) throws IOException {
        String resource = binaryName.replace('.', '/') + ".class";
        try (InputStream input = IsBlockLoadedRewriteTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(input, resource);
            ClassReader reader = new ClassReader(input);
            ClassNode node = new ClassNode();
            reader.accept(node, 0);
            return node;
        }
    }

    private static MethodNode method(ClassNode node, String name, String descriptor) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor)) {
                return method;
            }
        }
        return null;
    }

    private static List<String> names(List<AbstractInsnNode> code) {
        List<String> names = new ArrayList<>();
        for (AbstractInsnNode insn : code) {
            if (insn instanceof MethodInsnNode call) {
                names.add(call.name);
            } else if (insn instanceof TypeInsnNode type) {
                names.add(type.desc.substring(type.desc.lastIndexOf('/') + 1));
            } else {
                names.add(Integer.toString(insn.getOpcode()));
            }
        }
        return names;
    }

    private static int countType(List<AbstractInsnNode> code, String type) {
        int count = 0;
        for (AbstractInsnNode insn : code) {
            if (insn instanceof TypeInsnNode typeInsn && type.equals(typeInsn.desc)) {
                count++;
            }
        }
        return count;
    }

    private static int countOwner(List<AbstractInsnNode> code, String owner) {
        int count = 0;
        for (AbstractInsnNode insn : code) {
            if (insn instanceof MethodInsnNode call && owner.equals(call.owner)) {
                count++;
            }
            if (insn instanceof TypeInsnNode type && owner.equals(type.desc)) {
                count++;
            }
        }
        return count;
    }
}
