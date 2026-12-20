package org.gabbromc.gabbro;

/**
 * Named phase boundaries verified against BTA 8.0.1 dedicated-server bytecode.
 * Inclusive time is the method span. Exclusive time subtracts nested measured children.
 */
public enum TickPhase {
    PREPARE_CHUNK("prepareChunk"),
    LOAD_CHUNK("loadChunk"),
    GENERATE("generate"),
    DECORATE("decorate"),
    COMPRESS_PACKET("compressPacket"),
    SAVE_WORLD("saveWorld"),
    SAVE_CHUNKS("saveChunks"),
    SAVE_CHUNK("saveChunk"),
    UNLOAD_SAVE("unloadSave"),
    WORLD_TICK("worldTick"),
    LIGHTING("lighting"),
    ENTITIES("entities"),
    NETWORK("network");

    private final String id;

    TickPhase(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }
}
