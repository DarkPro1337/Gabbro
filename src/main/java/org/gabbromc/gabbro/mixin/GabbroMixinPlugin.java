package org.gabbromc.gabbro.mixin;

import java.util.List;
import java.util.Set;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.LoadedChunkLookupFlag;
import org.gabbromc.gabbro.SectionBlockReadFlag;
import org.gabbromc.gabbro.chunk.LoadedChunkConsistency;
import org.gabbromc.gabbro.chunk.SectionBlockReadProbe;
import org.gabbromc.gabbro.chunk.SectionBlockReadShape;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Selects optimization mixins before any of them are applied.
 * A malformed flag aborts startup here. There is no later toggle.
 * The section-block-read choice does not change the loaded-chunk lookup choice.
 */
public final class GabbroMixinPlugin implements IMixinConfigPlugin {
    private static final String SECTION_BLOCK_READ = "org.gabbromc.gabbro.mixin.ChunkSectionBlockReadMixin";

    private boolean loadedChunkLookup;
    private boolean sectionBlockRead;
    private boolean sectionAnnounced;

    @Override
    public void onLoad(String mixinPackage) {
        loadedChunkLookup = LoadedChunkLookupFlag.select();
        sectionBlockRead = SectionBlockReadFlag.select();
        LoadedChunkConsistency.select(loadedChunkLookup);
        SectionBlockReadProbe.select();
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
        if (mixinClassName.equals(SECTION_BLOCK_READ)) {
            return sectionBlockRead;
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
        if (mixinClassName.equals(SECTION_BLOCK_READ)) {
            SectionBlockReadShape.requireOriginal(targetClass);
        }
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (!mixinClassName.equals(SECTION_BLOCK_READ)) {
            return;
        }
        SectionBlockReadShape.requireTransformed(targetClass);
        if (!sectionAnnounced) {
            sectionAnnounced = true;
            GabbroServer.LOGGER.info("GABBRO_OPTIMIZATION id={} applied=true", SectionBlockReadFlag.ID);
        }
        if (SectionBlockReadProbe.enabled()) {
            GabbroServer.LOGGER.info(
                    "{} bytecode={}",
                    SectionBlockReadProbe.MARKER,
                    SectionBlockReadShape.describeBlockId(targetClass).replace('\n', ';'));
        }
    }
}
