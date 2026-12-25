package dev.example.seasoncycle.domain;

import org.bukkit.Material;

/**
 * What SeasonCycle did at a location. Ids are stored in chunks, so never
 * change or reuse one.
 */
public enum BlockEffectType {
    SNOW(1, Material.SNOW),
    ICE(2, Material.ICE),
    LEAF_LITTER(3, Material.LEAF_LITTER),
    /** The remaining types mark an empty spot whose leaf fell and should regrow. */
    LEAF_OAK(4, Material.OAK_LEAVES),
    LEAF_BIRCH(5, Material.BIRCH_LEAVES),
    LEAF_DARK_OAK(6, Material.DARK_OAK_LEAVES),
    LEAF_CHERRY(7, Material.CHERRY_LEAVES);

    private final int id;
    private final Material material;

    BlockEffectType(int id, Material material) {
        this.id = id;
        this.material = material;
    }

    public int id() {
        return id;
    }

    /** @return null for an id from a newer version */
    public static BlockEffectType byId(int id) {
        return id >= 1 && id <= values().length ? values()[id - 1] : null;
    }

    public Material material() {
        return material;
    }

    public boolean isFallenLeaf() {
        return this == LEAF_OAK || this == LEAF_BIRCH || this == LEAF_DARK_OAK || this == LEAF_CHERRY;
    }

    /** @return the fallen-leaf type for a deciduous leaf block, or null for any other material */
    public static BlockEffectType fallenLeaf(Material leaves) {
        return switch (leaves) {
            case OAK_LEAVES -> LEAF_OAK;
            case BIRCH_LEAVES -> LEAF_BIRCH;
            case DARK_OAK_LEAVES -> LEAF_DARK_OAK;
            case CHERRY_LEAVES -> LEAF_CHERRY;
            default -> null;
        };
    }
}
