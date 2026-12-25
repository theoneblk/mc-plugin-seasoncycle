package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.BlockCoord;
import dev.example.seasoncycle.domain.BlockEffectType;
import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;

/**
 * What SeasonCycle changed in one chunk. Kept in the chunk's own data, so the
 * server saves it together with the blocks it describes: after a crash or a
 * restored backup the two still agree, and unloaded chunks use no memory.
 */
final class ChunkRecord {

    private static final NamespacedKey BLOCKS = new NamespacedKey("seasoncycle", "blocks");
    private static final NamespacedKey LAST_PASS = new NamespacedKey("seasoncycle", "last_pass");
    private static final int Y_OFFSET = 2048;

    private final Chunk chunk;
    private final Map<BlockCoord, BlockEffectType> blocks = new HashMap<>();
    private boolean changed;

    ChunkRecord(Chunk chunk) {
        this.chunk = chunk;
        int[] packed = data().get(BLOCKS, PersistentDataType.INTEGER_ARRAY);
        if (packed != null) {
            for (int entry : packed) {
                BlockEffectType type = BlockEffectType.byId(entry >>> 20);
                if (type != null) {
                    blocks.put(new BlockCoord((chunk.getX() << 4) + (entry >>> 4 & 15),
                            (entry >>> 8 & 4095) - Y_OFFSET, (chunk.getZ() << 4) + (entry & 15)), type);
                }
            }
        }
    }

    /** An independent copy, safe to iterate while changing this record. */
    Map<BlockCoord, BlockEffectType> blocks() {
        return Map.copyOf(blocks);
    }

    BlockEffectType get(BlockCoord coord) {
        return blocks.get(coord);
    }

    void put(BlockCoord coord, BlockEffectType type) {
        changed |= blocks.put(coord, type) != type;
    }

    void remove(BlockCoord coord) {
        changed |= blocks.remove(coord) != null;
    }

    /**
     * When this chunk last had a pass before it unloaded; null if unknown. Cleared once read,
     * so that after a crash an old time cannot make the same hours count twice.
     */
    Long takeLastPass() {
        Long time = data().get(LAST_PASS, PersistentDataType.LONG);
        if (time != null) {
            data().remove(LAST_PASS);
        }
        return time;
    }

    /** Writes only real changes, because writing makes the server save the chunk again. */
    void save() {
        if (!changed) {
            return;
        }
        changed = false;
        if (blocks.isEmpty()) {
            data().remove(BLOCKS);
            data().remove(LAST_PASS);
            return;
        }
        data().set(BLOCKS, PersistentDataType.INTEGER_ARRAY, blocks.entrySet().stream()
                .mapToInt(e -> e.getValue().id() << 20 | e.getKey().y() + Y_OFFSET << 8
                        | (e.getKey().x() & 15) << 4 | e.getKey().z() & 15)
                .toArray());
    }

    /** Remembers the pass time, for chunks that have something to catch up on later. @return whether it did */
    boolean saveLastPass(long time) {
        if (blocks.isEmpty()) {
            return false;
        }
        data().set(LAST_PASS, PersistentDataType.LONG, time);
        return true;
    }

    private PersistentDataContainer data() {
        return chunk.getPersistentDataContainer();
    }
}
