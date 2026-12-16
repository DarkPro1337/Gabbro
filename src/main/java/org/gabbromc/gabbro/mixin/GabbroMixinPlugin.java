package org.gabbromc.gabbro.mixin;

import java.util.List;
import java.util.Set;
import org.gabbromc.gabbro.LoadedChunkLookupFlag;
import org.gabbromc.gabbro.chunk.IsBlockLoadedRewrite;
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

    @Override
    public void onLoad(String mixinPackage) {
        loadedChunkLookup = LoadedChunkLookupFlag.select();
        LoadedChunkConsistency.select(loadedChunkLookup);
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
        if ("org.gabbromc.gabbro.mixin.WorldChunkLookupMixin".equals(mixinClassName)) {
            IsBlockLoadedRewrite.apply(targetClass);
        }
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
