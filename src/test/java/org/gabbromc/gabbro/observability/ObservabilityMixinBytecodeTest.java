package org.gabbromc.gabbro.observability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Locks the new observability mixins to the pinned BTA descriptors, Mixin callback signatures,
 * constructor staticness, and verified injection counts. A mismatch fails before a server starts.
 */
class ObservabilityMixinBytecodeTest {
    private static final String CALLBACK = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";
    private static final String CALLBACK_RETURNABLE =
            "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;";
    private static final Path UPSTREAM = Path.of("upstream", "jars", "bta.v8.0.1.server.jar");

    @Test
    void observabilityMixinsMatchPinnedBytecodeAndMixinRules() throws IOException {
        assertTrue(Files.isRegularFile(UPSTREAM), "pinned server JAR is missing at " + UPSTREAM.toAbsolutePath());
        List<String> problems = new ArrayList<>();
        for (MixinSpec spec : mixins()) {
            problems.addAll(audit(spec));
        }
        assertEquals(List.of(), problems);
    }

    private static List<MixinSpec> mixins() {
        return List.of(
                inject(
                        "MinecraftServerLoopMixin",
                        "net/minecraft/server/MinecraftServer",
                        redirect("run", "()V", "java/lang/Thread", "sleep", "(J)V", 3, "gabbro$sleep", "(J)V")),
                inject(
                        "PlayerServerLoopMixin",
                        "net/minecraft/server/entity/player/PlayerServer",
                        head("tickSendChunks", "()V", 1, "gabbro$beforeSendChunks"),
                        returns("tickSendChunks", "()V", 2, "gabbro$afterSendChunks")),
                inject(
                        "NetworkListenThreadObservabilityMixin",
                        "net/minecraft/server/net/NetworkListenThread",
                        head("handleNetworkListenThread", "()V", 1, "gabbro$beforeNetwork"),
                        returns("handleNetworkListenThread", "()V", 1, "gabbro$afterNetwork")),
                inject(
                        "ChunkProviderServerPhaseMixin",
                        "net/minecraft/server/world/chunk/provider/ChunkProviderServer",
                        head(
                                "prepareChunk",
                                "(Lnet/minecraft/core/world/pos/ChunkPosc;Z)Lnet/minecraft/core/world/chunk/Chunk;",
                                1,
                                "gabbro$beforePrepare"),
                        returns(
                                "prepareChunk",
                                "(Lnet/minecraft/core/world/pos/ChunkPosc;Z)Lnet/minecraft/core/world/chunk/Chunk;",
                                1,
                                "gabbro$afterPrepare"),
                        head(
                                "loadChunkFromFile",
                                "(Lnet/minecraft/core/world/pos/ChunkPosc;)Lnet/minecraft/core/world/chunk/Chunk;",
                                1,
                                "gabbro$beforeLoad"),
                        returns(
                                "loadChunkFromFile",
                                "(Lnet/minecraft/core/world/pos/ChunkPosc;)Lnet/minecraft/core/world/chunk/Chunk;",
                                3,
                                "gabbro$afterLoad"),
                        head("tick", "()Z", 1, "gabbro$beforeUnloadSave"),
                        returns("tick", "()Z", 1, "gabbro$afterUnloadSave"),
                        head(
                                "saveChunks",
                                "(ZLnet/minecraft/core/world/ProgressListener;)Z",
                                1,
                                "gabbro$beforeSaveChunks"),
                        returns(
                                "saveChunks",
                                "(ZLnet/minecraft/core/world/ProgressListener;)Z",
                                2,
                                "gabbro$afterSaveChunks")),
                inject(
                        "ChunkGeneratorPhaseMixin",
                        "net/minecraft/core/world/generate/chunk/ChunkGenerator",
                        head("generate", "(II)Lnet/minecraft/core/world/chunk/Chunk;", 1, "gabbro$beforeGenerate"),
                        returns("generate", "(II)Lnet/minecraft/core/world/chunk/Chunk;", 1, "gabbro$afterGenerate"),
                        head("decorate", "(Lnet/minecraft/core/world/chunk/Chunk;)V", 1, "gabbro$beforeDecorate"),
                        returns("decorate", "(Lnet/minecraft/core/world/chunk/Chunk;)V", 1, "gabbro$afterDecorate")),
                inject(
                        "PacketBlockRegionUpdateMixin",
                        "net/minecraft/core/net/packet/PacketBlockRegionUpdate",
                        constructorHead(
                                "<init>",
                                "(IIIIIILnet/minecraft/core/world/World;)V",
                                1,
                                "gabbro$beforeCompress"),
                        constructorReturn(
                                "<init>",
                                "(IIIIIILnet/minecraft/core/world/World;)V",
                                1,
                                "gabbro$afterCompress")),
                inject(
                        "WorldPhaseMixin",
                        "net/minecraft/core/world/World",
                        head("saveWorld", "(ZLnet/minecraft/core/world/ProgressListener;Z)V", 1, "gabbro$beforeSaveWorld"),
                        returns("saveWorld", "(ZLnet/minecraft/core/world/ProgressListener;Z)V", 2, "gabbro$afterSaveWorld"),
                        head("updatingLighting", "()Z", 1, "gabbro$beforeLighting"),
                        returns("updatingLighting", "()Z", 1, "gabbro$afterLighting"),
                        head("updateEntities", "()V", 1, "gabbro$beforeEntities"),
                        returns("updateEntities", "()V", 1, "gabbro$afterEntities")),
                inject(
                        "WorldServerPhaseMixin",
                        "net/minecraft/server/world/WorldServer",
                        head("tick", "()V", 1, "gabbro$beforeWorldTick"),
                        returns("tick", "()V", 1, "gabbro$afterWorldTick")),
                inject(
                        "ChunkLoaderRegionPhaseMixin",
                        "net/minecraft/core/world/chunk/ChunkLoaderRegion",
                        head(
                                "saveChunk",
                                "(Lnet/minecraft/core/world/World;Lnet/minecraft/core/world/chunk/Chunk;)V",
                                1,
                                "gabbro$beforeSaveChunk"),
                        returns(
                                "saveChunk",
                                "(Lnet/minecraft/core/world/World;Lnet/minecraft/core/world/chunk/Chunk;)V",
                                1,
                                "gabbro$afterSaveChunk")));
    }

    private static List<String> audit(MixinSpec spec) throws IOException {
        List<String> problems = new ArrayList<>();
        ClassNode mixin = readMixin(spec.mixin);
        ClassNode target = readUpstream(spec.target);
        if (mixin == null) {
            problems.add("missing compiled mixin " + spec.mixin);
            return problems;
        }
        if (target == null) {
            problems.add("missing upstream class " + spec.target);
            return problems;
        }
        List<Handler> handlers = handlers(mixin);
        assertEquals(
                spec.hooks.size(),
                handlers.size(),
                spec.mixin + " handler count");
        for (Hook hook : spec.hooks) {
            MethodNode targetMethod = method(target, hook.targetName, hook.targetDesc);
            if (targetMethod == null) {
                problems.add(spec.mixin + " target missing " + hook.targetName + hook.targetDesc);
                continue;
            }
            Handler handler = findHandler(handlers, hook.handlerName);
            if (handler == null) {
                problems.add(spec.mixin + " missing handler " + hook.handlerName);
                continue;
            }
            problems.addAll(checkHook(spec, hook, targetMethod, handler));
        }
        return problems;
    }

    private static List<String> checkHook(MixinSpec spec, Hook hook, MethodNode targetMethod, Handler handler) {
        List<String> problems = new ArrayList<>();
        String prefix = spec.mixin + "." + hook.handlerName;
        if (hook.redirect) {
            int found = countInvokes(targetMethod, hook.invokeOwner, hook.invokeName, hook.invokeDesc);
            if (found != hook.count) {
                problems.add(prefix + " expected " + hook.count + " " + hook.invokeName + " calls, found " + found);
            }
            if (!handler.desc.equals(hook.handlerDesc)) {
                problems.add(prefix + " redirect descriptor " + handler.desc + " != " + hook.handlerDesc);
            }
            if (handler.require != hook.count || handler.expect != hook.count || handler.allow != hook.count) {
                problems.add(prefix + " redirect require/expect/allow must stay " + hook.count);
            }
            return problems;
        }
        int returns = countReturns(targetMethod);
        if ("RETURN".equals(hook.at) && returns != hook.count) {
            problems.add(prefix + " RETURN count " + returns + " != " + hook.count);
        }
        if ("HEAD".equals(hook.at) && hook.count != 1) {
            problems.add(prefix + " HEAD count must stay 1");
        }
        if (handler.require != hook.count || handler.expect != hook.count || handler.allow != hook.count) {
            problems.add(prefix + " require/expect/allow must stay " + hook.count);
        }
        if (!hook.at.equals(handler.at)) {
            problems.add(prefix + " injection point " + handler.at + " != " + hook.at);
        }
        String expected = expectedCallback(hook.targetName, hook.targetDesc);
        String simple = simpleCallback(hook.targetDesc);
        if (!handler.desc.equals(expected) && !handler.desc.equals(simple)) {
            problems.add(prefix + " descriptor " + handler.desc + " expected " + expected + " or " + simple);
        }
        if (hook.constructorHead && !handler.staticHandler) {
            problems.add(prefix + " constructor HEAD handler must be static");
        }
        if (!hook.constructorHead && hook.targetName.equals("<init>") && "HEAD".equals(hook.at) && !handler.staticHandler) {
            problems.add(prefix + " constructor HEAD handler must be static");
        }
        return problems;
    }

    private static String expectedCallback(String targetName, String targetDesc) {
        Type returnType = Type.getReturnType(targetDesc);
        String callback = "<init>".equals(targetName) || returnType.getSort() == Type.VOID
                ? CALLBACK
                : CALLBACK_RETURNABLE;
        return "(" + targetDesc.substring(1, targetDesc.indexOf(')')) + callback + ")V";
    }

    private static String simpleCallback(String targetDesc) {
        Type returnType = Type.getReturnType(targetDesc);
        String callback = returnType.getSort() == Type.VOID ? CALLBACK : CALLBACK_RETURNABLE;
        return "(" + callback + ")V";
    }

    private static int countReturns(MethodNode method) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) {
            int opcode = insn.getOpcode();
            if (opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN) {
                count++;
            }
        }
        return count;
    }

    private static int countInvokes(MethodNode method, String owner, String name, String desc) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call
                    && call.owner.equals(owner)
                    && call.name.equals(name)
                    && call.desc.equals(desc)) {
                count++;
            }
        }
        return count;
    }

    private static Handler findHandler(List<Handler> handlers, String name) {
        for (Handler handler : handlers) {
            if (handler.name.equals(name)) {
                return handler;
            }
        }
        return null;
    }

    private static MethodNode method(ClassNode node, String name, String descriptor) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor)) {
                return method;
            }
        }
        return null;
    }

    private static ClassNode readUpstream(String internalName) throws IOException {
        try (JarFile jar = new JarFile(UPSTREAM.toFile())) {
            var entry = jar.getJarEntry(internalName + ".class");
            assertNotNull(entry, "missing " + internalName);
            try (InputStream input = jar.getInputStream(entry)) {
                return node(input.readAllBytes());
            }
        }
    }

    private static ClassNode readMixin(String simpleName) throws IOException {
        String resource = "org/gabbromc/gabbro/mixin/" + simpleName + ".class";
        try (InputStream input = ObservabilityMixinBytecodeTest.class.getClassLoader().getResourceAsStream(resource)) {
            if (input == null) {
                return null;
            }
            return node(input.readAllBytes());
        }
    }

    private static ClassNode node(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.SKIP_FRAMES);
        return node;
    }

    private static List<Handler> handlers(ClassNode mixin) {
        List<Handler> handlers = new ArrayList<>();
        mixin.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    private String at;
                    private int require = -1;
                    private int expect = -1;
                    private int allow = -1;
                    private boolean inject;
                    private boolean redirect;

                    @Override
                    public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
                        if ("Lorg/spongepowered/asm/mixin/injection/Inject;".equals(annotation)) {
                            inject = true;
                            return injectVisitor();
                        }
                        if ("Lorg/spongepowered/asm/mixin/injection/Redirect;".equals(annotation)) {
                            redirect = true;
                            return injectVisitor();
                        }
                        return null;
                    }

                    private AnnotationVisitor injectVisitor() {
                        return new AnnotationVisitor(Opcodes.ASM9) {
                            @Override
                            public void visit(String key, Object value) {
                                if ("require".equals(key)) {
                                    require = (Integer) value;
                                } else if ("expect".equals(key)) {
                                    expect = (Integer) value;
                                } else if ("allow".equals(key)) {
                                    allow = (Integer) value;
                                }
                            }

                            @Override
                            public AnnotationVisitor visitArray(String key) {
                                if (!"at".equals(key)) {
                                    return null;
                                }
                                return new AnnotationVisitor(Opcodes.ASM9) {
                                    @Override
                                    public AnnotationVisitor visitAnnotation(String ignored, String desc) {
                                        return new AnnotationVisitor(Opcodes.ASM9) {
                                            @Override
                                            public void visit(String atKey, Object value) {
                                                if ("value".equals(atKey)) {
                                                    at = String.valueOf(value);
                                                }
                                            }
                                        };
                                    }
                                };
                            }
                        };
                    }

                    @Override
                    public void visitEnd() {
                        if (inject || redirect) {
                            handlers.add(new Handler(
                                    name,
                                    descriptor,
                                    (access & Opcodes.ACC_STATIC) != 0,
                                    at,
                                    require,
                                    expect,
                                    allow,
                                    redirect));
                        }
                    }
                };
            }
        });
        return handlers;
    }

    private static MixinSpec inject(String mixin, String target, Hook... hooks) {
        return new MixinSpec(mixin, target, List.of(hooks));
    }

    private static Hook head(String name, String desc, int count, String handler) {
        return new Hook(name, desc, "HEAD", count, handler, false, false, null, null, null, null);
    }

    private static Hook returns(String name, String desc, int count, String handler) {
        return new Hook(name, desc, "RETURN", count, handler, false, false, null, null, null, null);
    }

    private static Hook constructorHead(String name, String desc, int count, String handler) {
        return new Hook(name, desc, "HEAD", count, handler, false, true, null, null, null, null);
    }

    private static Hook constructorReturn(String name, String desc, int count, String handler) {
        return new Hook(name, desc, "RETURN", count, handler, false, false, null, null, null, null);
    }

    private static Hook redirect(
            String name,
            String desc,
            String owner,
            String invoke,
            String invokeDesc,
            int count,
            String handler,
            String handlerDesc) {
        return new Hook(name, desc, "INVOKE", count, handler, true, false, owner, invoke, invokeDesc, handlerDesc);
    }

    private record MixinSpec(String mixin, String target, List<Hook> hooks) {
    }

    private record Hook(
            String targetName,
            String targetDesc,
            String at,
            int count,
            String handlerName,
            boolean redirect,
            boolean constructorHead,
            String invokeOwner,
            String invokeName,
            String invokeDesc,
            String handlerDesc) {
    }

    private record Handler(
            String name,
            String desc,
            boolean staticHandler,
            String at,
            int require,
            int expect,
            int allow,
            boolean redirect) {
    }
}
