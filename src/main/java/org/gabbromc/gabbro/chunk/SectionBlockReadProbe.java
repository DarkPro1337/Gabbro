package org.gabbromc.gabbro.chunk;

import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.pos.ChunkTilePos;
import net.minecraft.core.world.pos.TilePos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.WorldServer;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.SectionBlockReadPoints;

/**
 * Opt-in reads of one loaded chunk through {@code Chunk.getBlockId(ChunkTilePosc)}.
 * Performance sessions leave the property unset. The read does not write blocks.
 */
public final class SectionBlockReadProbe {
    public static final String PROPERTY = "gabbro.diagnostic.section-block-read";
    public static final String MARKER = "GABBRO_SECTION_BLOCK_READ";

    private static final Object GATE = new Object();
    private static Boolean effective;

    private SectionBlockReadProbe() {
    }

    public static void select() {
        boolean value = parse(System.getProperty(PROPERTY));
        synchronized (GATE) {
            if (effective == null) {
                effective = value;
                return;
            }
            if (effective.booleanValue() != value) {
                throw new IllegalStateException(PROPERTY + " is already " + effective);
            }
        }
    }

    public static boolean enabled() {
        Boolean value;
        synchronized (GATE) {
            value = effective;
        }
        if (value == null) {
            throw new IllegalStateException(PROPERTY + " has not been selected");
        }
        return value;
    }

    @SuppressWarnings("deprecation")
    public static void afterWorlds(MinecraftServer server) {
        if (!enabled()) {
            return;
        }
        WorldServer world = server.getDimensionWorld(0);
        if (world == null) {
            throw new IllegalStateException("section block read probe has no overworld");
        }
        TilePos spawn = world.getSpawnPoint();
        int chunkX = spawn.x >> 4;
        int chunkZ = spawn.z >> 4;
        Chunk chunk = world.getChunkFromChunkCoords(chunkX, chunkZ);
        GabbroServer.LOGGER.info("{} key={} id={}", MARKER, SectionBlockReadPoints.SPAWN_CHUNK_KEY, chunkX + "," + chunkZ);
        int delegate = chunk.getBlockID(0, 64, 0);
        int direct = chunk.getBlockId(new ChunkTilePos(0, 64, 0));
        if (delegate != direct) {
            throw new IllegalStateException("getBlockID and getBlockId disagree at local 0,64,0");
        }
        log(SectionBlockReadPoints.DELEGATE_KEY, delegate);
        for (int[] point : SectionBlockReadPoints.LOCAL) {
            int id = chunk.getBlockId(new ChunkTilePos(point[0], point[1], point[2]));
            if (id < 0 || id > SectionBlockRead.BLOCK_ID_MASK) {
                throw new IllegalStateException("section block read returned " + id);
            }
            log(SectionBlockReadPoints.key(point[0], point[1], point[2]), id);
        }
    }

    static void resetForTests() {
        synchronized (GATE) {
            effective = null;
        }
    }

    private static void log(String key, int id) {
        GabbroServer.LOGGER.info("{} key={} id={}", MARKER, key, id);
    }

    private static boolean parse(String raw) {
        if (raw == null || raw.equals("false")) {
            return false;
        }
        if (raw.equals("true")) {
            return true;
        }
        throw new IllegalArgumentException(PROPERTY + " must be true or false when it is set");
    }
}
