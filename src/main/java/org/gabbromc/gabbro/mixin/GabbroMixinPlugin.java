package org.gabbromc.gabbro.mixin;

import java.util.List;
import java.util.Set;
import org.gabbromc.gabbro.LoadedChunkLookupFlag;
import org.gabbromc.gabbro.ObservabilityFlags;
import org.gabbromc.gabbro.chunk.LoadedChunkConsistency;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Selects the loaded-chunk mixins before any of them are applied.
 * A malformed flag aborts startup here. There is no later toggle.
 */
public final class GabbroMixinPlugin implements IMixinConfigPlugin {
    private boolean loadedChunkLookup;
    private ObservabilityFlags.Snapshot observability;

    @Override
    public void onLoad(String mixinPackage) {
        loadedChunkLookup = LoadedChunkLookupFlag.select();
        LoadedChunkConsistency.select(loadedChunkLookup);
        observability = ObservabilityFlags.select();
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.equals("org.gabbromc.gabbro.mixin.ChunkProviderServerMixin")
                || mixinClassName.equals("org.gabbromc.gabbro.mixin.WorldChunkLookupMixin")) {
            return loadedChunkLookup;
        }
        if (mixinClassName.equals("org.gabbromc.gabbro.mixin.MinecraftServerLoopMixin")
                || mixinClassName.equals("org.gabbromc.gabbro.mixin.PlayerServerLoopMixin")) {
            return observability.loop();
        }
        if (mixinClassName.equals("org.gabbromc.gabbro.mixin.NetworkListenThreadObservabilityMixin")) {
            return observability.loop() || observability.phases();
        }
        if (mixinClassName.equals("org.gabbromc.gabbro.mixin.ChunkProviderServerPhaseMixin")
                || mixinClassName.equals("org.gabbromc.gabbro.mixin.ChunkGeneratorPhaseMixin")
                || mixinClassName.equals("org.gabbromc.gabbro.mixin.PacketBlockRegionUpdateMixin")
                || mixinClassName.equals("org.gabbromc.gabbro.mixin.WorldPhaseMixin")
                || mixinClassName.equals("org.gabbromc.gabbro.mixin.WorldServerPhaseMixin")
                || mixinClassName.equals("org.gabbromc.gabbro.mixin.ChunkLoaderRegionPhaseMixin")) {
            return observability.phases();
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
