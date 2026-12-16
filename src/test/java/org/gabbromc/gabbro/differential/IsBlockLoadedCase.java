package org.gabbromc.gabbro.differential;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.world.WorldSource;
import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.pos.TilePos;
import net.minecraft.core.world.pos.TilePosc;
import org.gabbromc.gabbro.LoadedChunkLookupFlag;
import org.gabbromc.gabbro.chunk.BlockLoadedAnswer;
import org.gabbromc.gabbro.chunk.IsBlockLoadedRewrite;
import org.gabbromc.gabbro.chunk.LoadedChunkView;
import org.gabbromc.gabbro.harness.differential.Attempt;
import org.gabbromc.gabbro.harness.differential.AttemptSource;
import org.gabbromc.gabbro.harness.differential.CaseDefinition;
import org.gabbromc.gabbro.harness.differential.Exclusion;
import org.gabbromc.gabbro.harness.differential.Observation;
import org.gabbromc.gabbro.harness.differential.ObservationSet;
import org.gabbromc.gabbro.mixin.GabbroMixinPlugin;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Differential case for the rewritten {@code isBlockLoaded(TilePosc)} path.
 * The portable bounds case does not call that method.
 */
public final class IsBlockLoadedCase {
    private static final int[][] INSIDE = {
        {0, 64, 0, 1},
        {32, 64, 32, 0},
        {-1, 64, -1, 1},
        {-16, 64, -16, 1},
        {-17, 64, -17, 0},
        {15, 64, 15, 1},
        {16, 64, -16, 0},
        {-32_000_000, 64, -32_000_000, 0},
        {32_000_000, 255, 32_000_000, 0}
    };
    private static final int[][] OUTSIDE = {
        {0, -1, 0},
        {0, 256, 0},
        {32_000_001, 64, 0},
        {-32_000_001, 64, 0},
        {Integer.MIN_VALUE, 64, 0}
    };

    private IsBlockLoadedCase() {
    }

    public static CaseDefinition definition() {
        Map<String, String> expected = new LinkedHashMap<>();
        List<String> compared = new ArrayList<>();
        for (int[] point : INSIDE) {
            String suffix = point[0] + "." + point[1] + "." + point[2];
            add(compared, expected, Observation.Kind.BOUNDS, "pos." + suffix, "inside");
            add(compared, expected, Observation.Kind.MEMBERSHIP, "pos." + suffix, point[3] == 1 ? "present" : "absent");
            add(compared, expected, Observation.Kind.SCENARIO, "index." + suffix, "consulted");
        }
        for (int[] point : OUTSIDE) {
            String suffix = point[0] + "." + point[1] + "." + point[2];
            add(compared, expected, Observation.Kind.BOUNDS, "pos." + suffix, "outside");
            add(compared, expected, Observation.Kind.SCENARIO, "index." + suffix, "not-consulted");
            add(compared, expected, Observation.Kind.SCENARIO, "answer." + suffix, "false");
        }
        add(compared, expected, Observation.Kind.SCENARIO, "callback-allocation", "absent");
        add(compared, expected, Observation.Kind.SCENARIO, "fast-path-chunkpos", "absent");
        add(compared, expected, Observation.Kind.SCENARIO, "fallback-chunkpos", "present");
        add(compared, expected, Observation.Kind.SCENARIO, "fallback-is-chunk-loaded", "present");
        add(compared, expected, Observation.Kind.SCENARIO, "flag-off", "untransformed");
        add(compared, expected, Observation.Kind.SCENARIO, "flag-on", "selected");
        return CaseDefinition.create(
                "loaded-chunk-is-block-loaded",
                "none",
                "none",
                List.of(
                        "Call BlockLoadedAnswer.fromView through TilePos.inBounds and a fixed loaded set.",
                        "Cover loaded and unloaded chunks, negative coordinates, 16-block boundaries, and out-of-bounds positions.",
                        "Read the rewritten isBlockLoaded instructions for callback allocation and the original fallback.",
                        "Select the lookup mixins only when the startup property is true."),
                List.of(new CaseDefinition.Configuration(
                        "answer",
                        "portable",
                        "not-applicable",
                        "",
                        Set.of(Observation.Kind.BOUNDS, Observation.Kind.MEMBERSHIP, Observation.Kind.SCENARIO))),
                compared,
                expected,
                List.of(new Exclusion(
                        "fallback-chunkpos-allocation",
                        "A provider that is not a LoadedChunkView still runs the original new ChunkPos tail. "
                                + "That allocation is not an answer from the supported path.")),
                2);
    }

    public static AttemptSource source() {
        return (definition, configuration, repetition) -> {
            try {
                return Attempt.completed(
                        configuration.id,
                        repetition,
                        ObservationSet.of(observations()),
                        "portable",
                        "none",
                        "not-applicable",
                        "not-applicable",
                        "BlockLoadedAnswer.fromView and IsBlockLoadedRewrite");
            } catch (RuntimeException | IOException exception) {
                String message = exception.getMessage() == null ? exception.toString() : exception.getMessage();
                return Attempt.stopped(
                        Attempt.Execution.FAILED,
                        configuration.id,
                        repetition,
                        "portable",
                        "none",
                        "not-applicable",
                        "BlockLoadedAnswer.fromView",
                        message);
            }
        };
    }

    private static void add(
            List<String> compared, Map<String, String> expected, Observation.Kind kind, String key, String value) {
        Observation observation = Observation.of(kind, Observation.Scope.CROSS_PROCESS, key, value);
        compared.add(observation.id());
        expected.put(observation.id(), value);
    }

    private static List<Observation> observations() throws IOException {
        List<Observation> observations = new ArrayList<>();
        WorldSource world = world();
        for (int[] point : INSIDE) {
            View view = new View();
            TilePosc position = new TilePos(point[0], point[1], point[2]);
            boolean loaded = BlockLoadedAnswer.fromView(view, position, world);
            String suffix = point[0] + "." + point[1] + "." + point[2];
            observations.add(bounds("pos." + suffix, position.inBounds(world)));
            observations.add(membership("pos." + suffix, loaded));
            observations.add(scenario("index." + suffix, view.calls.isEmpty() ? "not-consulted" : "consulted"));
        }
        for (int[] point : OUTSIDE) {
            View view = new View();
            TilePosc position = new TilePos(point[0], point[1], point[2]);
            boolean loaded = BlockLoadedAnswer.fromView(view, position, world);
            String suffix = point[0] + "." + point[1] + "." + point[2];
            observations.add(bounds("pos." + suffix, position.inBounds(world)));
            observations.add(scenario("index." + suffix, view.calls.isEmpty() ? "not-consulted" : "consulted"));
            observations.add(scenario("answer." + suffix, Boolean.toString(loaded)));
        }
        observations.addAll(bytecode());
        observations.add(scenario("flag-off", flagSelectsMixin(false) ? "selected" : "untransformed"));
        observations.add(scenario("flag-on", flagSelectsMixin(true) ? "selected" : "untransformed"));
        return observations;
    }

    private static List<Observation> bytecode() throws IOException {
        ClassNode world = worldNode();
        IsBlockLoadedRewrite.apply(world);
        MethodNode method = null;
        for (MethodNode candidate : world.methods) {
            if (IsBlockLoadedRewrite.METHOD.equals(candidate.name)
                    && IsBlockLoadedRewrite.DESCRIPTOR.equals(candidate.desc)) {
                method = candidate;
            }
        }
        if (method == null) {
            throw new IllegalStateException("rewritten isBlockLoaded is missing");
        }
        List<AbstractInsnNode> code = IsBlockLoadedRewrite.executable(method);
        int fastReturn = -1;
        for (int index = 0; index < code.size(); index++) {
            AbstractInsnNode insn = code.get(index);
            if (insn instanceof MethodInsnNode call
                    && call.getOpcode() == Opcodes.INVOKESTATIC
                    && "fromView".equals(call.name)) {
                fastReturn = index + 1;
            }
        }
        if (fastReturn < 0 || fastReturn >= code.size() || code.get(fastReturn).getOpcode() != Opcodes.IRETURN) {
            throw new IllegalStateException("rewritten isBlockLoaded has no fast return");
        }
        boolean callback = false;
        boolean fastChunkPos = false;
        boolean fallbackChunkPos = false;
        boolean fallbackCall = false;
        for (int index = 0; index < code.size(); index++) {
            AbstractInsnNode insn = code.get(index);
            if (insn instanceof TypeInsnNode type
                    && type.desc.contains("CallbackInfoReturnable")) {
                callback = true;
            }
            if (insn instanceof TypeInsnNode type
                    && type.getOpcode() == Opcodes.NEW
                    && "net/minecraft/core/world/pos/ChunkPos".equals(type.desc)) {
                if (index < fastReturn) {
                    fastChunkPos = true;
                } else {
                    fallbackChunkPos = true;
                }
            }
            if (index > fastReturn
                    && insn instanceof MethodInsnNode call
                    && "isChunkLoaded".equals(call.name)
                    && "(Lnet/minecraft/core/world/pos/ChunkPosc;)Z".equals(call.desc)) {
                fallbackCall = true;
            }
        }
        return List.of(
                scenario("callback-allocation", callback ? "present" : "absent"),
                scenario("fast-path-chunkpos", fastChunkPos ? "present" : "absent"),
                scenario("fallback-chunkpos", fallbackChunkPos ? "present" : "absent"),
                scenario("fallback-is-chunk-loaded", fallbackCall ? "present" : "absent"));
    }

    private static boolean flagSelectsMixin(boolean enabled) {
        LoadedChunkLookupFlag.resetForTests();
        if (enabled) {
            System.setProperty(LoadedChunkLookupFlag.PROPERTY, "true");
        } else {
            System.clearProperty(LoadedChunkLookupFlag.PROPERTY);
        }
        try {
            GabbroMixinPlugin plugin = new GabbroMixinPlugin();
            plugin.onLoad("org.gabbromc.gabbro.mixin");
            return plugin.shouldApplyMixin(
                    "net.minecraft.core.world.World", "org.gabbromc.gabbro.mixin.WorldChunkLookupMixin");
        } finally {
            LoadedChunkLookupFlag.resetForTests();
            System.clearProperty(LoadedChunkLookupFlag.PROPERTY);
        }
    }

    private static ClassNode worldNode() throws IOException {
        Path jar = Path.of("upstream", "jars", "bta.v8.0.1.server.jar");
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException("pinned server JAR is missing at " + jar.toAbsolutePath());
        }
        try (var archive = new java.util.jar.JarFile(jar.toFile())) {
            var entry = archive.getEntry("net/minecraft/core/world/World.class");
            if (entry == null) {
                throw new IllegalStateException("World.class is missing from the pinned server JAR");
            }
            ClassReader reader = new ClassReader(archive.getInputStream(entry).readAllBytes());
            ClassNode node = new ClassNode();
            reader.accept(node, 0);
            return node;
        }
    }

    private static WorldSource world() {
        return (WorldSource) Proxy.newProxyInstance(
                WorldSource.class.getClassLoader(),
                new Class<?>[] {WorldSource.class},
                (proxy, method, args) -> {
                    if ("getHeightBlocks".equals(method.getName()) && method.getParameterCount() == 0) {
                        return 256;
                    }
                    if ("equals".equals(method.getName())) {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    if ("toString".equals(method.getName())) {
                        return "height-256";
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private static Observation bounds(String key, boolean inside) {
        return Observation.of(
                Observation.Kind.BOUNDS, Observation.Scope.CROSS_PROCESS, key, inside ? "inside" : "outside");
    }

    private static Observation membership(String key, boolean present) {
        return Observation.of(
                Observation.Kind.MEMBERSHIP, Observation.Scope.CROSS_PROCESS, key, present ? "present" : "absent");
    }

    private static Observation scenario(String key, String value) {
        return Observation.of(Observation.Kind.SCENARIO, Observation.Scope.CROSS_PROCESS, key, value);
    }

    private static final class View implements LoadedChunkView {
        private final List<String> calls = new ArrayList<>();

        @Override
        public Chunk gabbro$loadedOrNull(int chunkX, int chunkZ) {
            return null;
        }

        @Override
        public boolean gabbro$isLoaded(int chunkX, int chunkZ) {
            calls.add(chunkX + "," + chunkZ);
            return (chunkX == 0 && chunkZ == 0) || (chunkX == -1 && chunkZ == -1);
        }
    }
}
