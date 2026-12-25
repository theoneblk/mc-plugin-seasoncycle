package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.BlockCoord;
import dev.example.seasoncycle.domain.BlockEffectSettings;
import dev.example.seasoncycle.domain.BlockEffectType;
import dev.example.seasoncycle.domain.FarmingSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.service.BlockEffectModel.Action;
import dev.example.seasoncycle.service.BlockEffectModel.Column;
import dev.example.seasoncycle.service.BlockEffectModel.SurfaceKind;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Snow;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;

/**
 * Applies bounded seasonal changes to loaded chunks: snow and ice, leaves that
 * fall and regrow, frost on exposed crops, and farmland drying in a drought.
 *
 * <p>Snow, ice, leaf litter and fallen leaves are recorded in their chunk when
 * made, and only recorded locations are ever reverted. A record alone is never trusted: the
 * block there must still be what SeasonCycle left, otherwise the record is
 * dropped and the block is treated like any other.
 *
 * <p>While block effects are turned off, passes only undo what is still recorded, whatever the
 * season, and make no new changes. The same goes for places tagged as untouched.
 */
public final class BlockEffectEngine {

    /** Vanilla's limit: brighter spots than this neither freeze nor collect snow. */
    private static final int MAX_BLOCK_LIGHT = 9;
    private static final double TICKS_PER_MINUTE = 1200.0;
    /** A chunk's first pass counts as this long. */
    private static final long FIRST_PASS_TICKS = 1200;
    /** Per world. Passes rotate through every loaded chunk, and each makes up for the time since its last turn. */
    static final int MAX_CHUNKS_PER_RUN = 10;
    /** Longest absence made up for at once, so returning to a farm does not ruin it instantly. */
    private static final long MAX_CATCH_UP_TICKS = 24000;
    private static final int LITTER_SEARCH_DEPTH = 30;
    /** Vanilla's distance from a log at which a leaf decays. */
    private static final int UNSUPPORTED = 7;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** Temperature at a block, including season and weather event. */
    @FunctionalInterface
    public interface Temperature {
        double at(int x, int y, int z);
    }

    /** Whether a block is in a region that has a certain tag. */
    @FunctionalInterface
    public interface Area {
        boolean covers(int x, int y, int z);
    }

    /**
     * Conditions shared by every column in one pass over a world.
     *
     * @param now the world's season clock in ticks; differences between passes set how much happens
     */
    public record Conditions(Season season, boolean storming, boolean drought, long now,
            Temperature temperature, Area greenhouse, Area untouched, FarmingSettings farming) {
    }

    private record ChunkKey(UUID worldId, int x, int z) {

        static ChunkKey of(Chunk chunk) {
            return new ChunkKey(chunk.getWorld().getUID(), chunk.getX(), chunk.getZ());
        }
    }

    /** One chunk's turn. */
    private record Pass(World world, ChunkRecord record, Conditions conditions, double minutes) {
    }

    /** Season clock at each loaded chunk's last pass. */
    private final Map<ChunkKey, Long> lastPass = new HashMap<>();
    /** Records of loaded chunks, dropped on unload. Lets block events skip re-reading the chunk. */
    private final Map<ChunkKey, ChunkRecord> loadedRecords = new HashMap<>();
    /**
     * Last pass of chunks that unloaded within the last {@link #FIRST_PASS_TICKS} with nothing
     * recorded in them. Without it, every reload would count as another first pass.
     */
    private final Map<ChunkKey, Long> justUnloaded = new HashMap<>();
    private final Map<UUID, Integer> chunkCursor = new HashMap<>();
    private final Predicate<Block> canHoldSnow;
    private final Predicate<Material> isLog;
    private final DoubleSupplier random;
    private BlockEffectSettings settings;

    public BlockEffectEngine(BlockEffectSettings settings) {
        this(settings, block -> block.canPlace(Material.SNOW.createBlockData()), Tag.LOGS::isTagged,
                () -> ThreadLocalRandom.current().nextDouble());
    }

    /** Package-visible so tests can run without a server's registries. */
    BlockEffectEngine(BlockEffectSettings settings, Predicate<Block> canHoldSnow,
            Predicate<Material> isLog, DoubleSupplier random) {
        this.settings = settings;
        this.canHoldSnow = canHoldSnow;
        this.isLog = isLog;
        this.random = random;
    }

    public void updateSettings(BlockEffectSettings settings) {
        this.settings = settings;
    }

    /**
     * The loaded chunk's record, decoded from its data once rather than on every block event.
     * Each caller saves its changes before returning, so the cached copy matches the chunk.
     */
    private ChunkRecord open(Chunk chunk) {
        ChunkKey key = ChunkKey.of(chunk);
        ChunkRecord cached = loadedRecords.get(key);
        if (cached != null) {
            return cached;
        }
        ChunkRecord record = new ChunkRecord(chunk);
        loadedRecords.put(key, record);
        return record;
    }

    /** Someone or something else changed this block, so it is no longer ours to revert. */
    public void forget(Block block) {
        ChunkRecord record = open(block.getChunk());
        record.remove(coordOf(block));
        record.save();
    }

    /** Call as a chunk unloads, so that its next pass knows how long it was away. */
    public void unload(Chunk chunk) {
        ChunkKey key = ChunkKey.of(chunk);
        ChunkRecord record = loadedRecords.remove(key);
        Long time = lastPass.remove(key);
        // A chunk that had a pass always has its record cached.
        if (time != null && !record.saveLastPass(time)) {
            justUnloaded.put(key, time);
        }
    }

    /**
     * Call when a world unloads, and for every world as the plugin stops. The server sends no
     * chunk unload events after the plugin stops, nor for a world unloaded without saving.
     */
    public void suspend(World world) {
        for (Chunk chunk : world.getLoadedChunks()) {
            unload(chunk);
        }
        justUnloaded.keySet().removeIf(key -> key.worldId().equals(world.getUID()));
        chunkCursor.remove(world.getUID());
    }

    /**
     * Thinning a canopy can leave neighbouring leaves unsupported, and vanilla then decays
     * them. Those are our doing, so they are recorded to regrow too.
     */
    public void recordDecay(Block leaf) {
        BlockEffectType type = BlockEffectType.fallenLeaf(leaf.getType());
        if (type == null) {
            return;
        }
        World world = leaf.getWorld();
        BlockCoord c = coordOf(leaf);
        for (BlockCoord neighbour : neighbours(c)) {
            if (isLoaded(world, neighbour) && isFallen(world, neighbour)) {
                ChunkRecord record = open(leaf.getChunk());
                record.put(c, type);
                record.save();
                return;
            }
        }
    }

    /** Only for a spot in a loaded chunk. */
    private boolean isFallen(World world, BlockCoord coord) {
        return isFallen(open(world.getChunkAt(coord.x() >> 4, coord.z() >> 4)), coord);
    }

    private static boolean isFallen(ChunkRecord record, BlockCoord coord) {
        BlockEffectType type = record.get(coord);
        return type != null && type.isFallenLeaf();
    }

    /** Runs one bounded pass over a subset of a world's currently loaded chunks. */
    public void tick(World world, Conditions conditions) {
        // Older ones would get a full first pass anyway.
        justUnloaded.entrySet().removeIf(entry -> entry.getKey().worldId().equals(world.getUID())
                && entry.getValue() <= conditions.now() - FIRST_PASS_TICKS);
        Chunk[] loaded = world.getLoadedChunks();
        if (loaded.length == 0) {
            return;
        }
        int count = Math.min(MAX_CHUNKS_PER_RUN, loaded.length);
        int start = chunkCursor.getOrDefault(world.getUID(), 0) % loaded.length;
        for (int i = 0; i < count; i++) {
            Chunk chunk = loaded[(start + i) % loaded.length];
            if (isSurrounded(world, chunk)) {
                processChunk(world, chunk, conditions);
            }
        }
        chunkCursor.put(world.getUID(), (start + count) % loaded.length);
    }

    /**
     * Changing a block updates the ones beside it, and the server loads, or even generates, a
     * missing chunk to do so. Chunks at the rim of the loaded area catch up once it has grown.
     */
    private static boolean isSurrounded(World world, Chunk chunk) {
        for (int[] side : SIDES) {
            if (!world.isChunkLoaded(chunk.getX() + side[0], chunk.getZ() + side[1])) {
                return false;
            }
        }
        return true;
    }

    private void processChunk(World world, Chunk chunk, Conditions conditions) {
        ChunkRecord record = open(chunk);
        ChunkKey key = ChunkKey.of(chunk);
        Long previous = lastPass.get(key);
        if (previous == null) {
            previous = record.takeLastPass();
        }
        Long unloaded = justUnloaded.remove(key);
        if (previous == null) {
            long first = conditions.now() - FIRST_PASS_TICKS;
            previous = unloaded == null ? first : Math.max(first, unloaded);
        }
        // Never negative, should the clock have moved back.
        long elapsed = Math.max(0, Math.min(MAX_CATCH_UP_TICKS, conditions.now() - previous));
        lastPass.put(key, conditions.now());
        Pass pass = new Pass(world, record, conditions, elapsed / TICKS_PER_MINUTE);

        boolean[] thinned = new boolean[256];
        record.blocks().forEach((coord, type) -> {
            if (type.isFallenLeaf()) {
                if (!regrowLeaf(pass, coord, type)) {
                    thinned[(coord.x() & 15) << 4 | coord.z() & 15] = true;
                }
            } else if (type == BlockEffectType.LEAF_LITTER) {
                clearLitter(pass, coord);
            } else {
                updateFrozen(pass, coord, type);
            }
        });

        if (settings.enabled()) {
            int baseX = chunk.getX() << 4;
            int baseZ = chunk.getZ() << 4;
            for (int dx = 0; dx < 16; dx++) {
                for (int dz = 0; dz < 16; dz++) {
                    processColumn(pass, baseX + dx, baseZ + dz, thinned[dx << 4 | dz]);
                }
            }
        }
        record.save();
    }

    /** Whether a change of ours must not be here, so it is undone and not made again. */
    private boolean isUndone(Pass pass, BlockCoord coord, BlockEffectType type) {
        Area untouched = pass.conditions().untouched();
        // Snow and litter also lie on the top of a place, such as on a roof.
        boolean lies = type == BlockEffectType.SNOW || type == BlockEffectType.LEAF_LITTER;
        return !settings.enabled() || untouched.covers(coord.x(), coord.y(), coord.z())
                || lies && untouched.covers(coord.x(), coord.y() - 1, coord.z());
    }

    /** Our own snow and ice, found by record so that it thaws even after something covers it. */
    private void updateFrozen(Pass pass, BlockCoord coord, BlockEffectType type) {
        World world = pass.world();
        Block block = world.getBlockAt(coord.x(), coord.y(), coord.z());
        if (block.getType() != type.material()) {
            pass.record().remove(coord);
            return;
        }
        if (isUndone(pass, coord, type)
                || type == BlockEffectType.ICE && isWarmedByMagma(world, coord)) {
            block.setType(type == BlockEffectType.ICE ? Material.WATER : Material.AIR);
            pass.record().remove(coord);
            return;
        }
        // The heightmap skips snow layers, so under open sky it reports the block below them.
        boolean snowing = type == BlockEffectType.SNOW && pass.conditions().storming()
                && world.getHighestBlockYAt(coord.x(), coord.z()) <= coord.y();
        Column column = type == BlockEffectType.ICE
                ? new Column(SurfaceKind.OWNED_ICE, 0, 0, 0, false)
                : new Column(SurfaceKind.OWNED_SNOW, ((Snow) block.getBlockData()).getLayers(),
                        ColumnNoise.smooth(coord.x(), coord.z()), 0, false);
        apply(pass, decide(pass, column, coord, snowing), block, coord);
    }

    private void processColumn(Pass pass, int x, int z, boolean alreadyThin) {
        Block highest = pass.world().getHighestBlockAt(x, z);
        BlockCoord coord = new BlockCoord(x, highest.getY(), z);
        BlockData data = highest.getBlockData();
        if (tendField(pass, highest, data)) {
            return;
        }
        SurfaceKind kind = classify(highest, data);
        boolean storming = pass.conditions().storming();
        // Most columns cannot change now, and end here before the biome is looked up.
        boolean mayChange = switch (kind) {
            case OTHER -> false;
            case OPEN_SURFACE -> storming;
            case DECIDUOUS_LEAVES -> storming || pass.conditions().season() == Season.AUTUMN;
            default -> true;
        };
        if (mayChange) {
            Column column = new Column(kind, 0, ColumnNoise.smooth(x, z), ColumnNoise.hash(x, z), alreadyThin);
            apply(pass, decide(pass, column, coord, storming), highest, coord);
        }
    }

    private Action decide(Pass pass, Column column, BlockCoord coord, boolean storming) {
        return BlockEffectModel.decide(column, pass.conditions().season(),
                pass.conditions().temperature().at(coord.x(), coord.y(), coord.z()), storming,
                pass.minutes(), random.getAsDouble(), settings);
    }

    /**
     * Frost and drought. The heightmap skips crops, so a field shows up as its soil.
     *
     * @return whether this column is farmland or a crop, so has nothing else to do
     */
    private boolean tendField(Pass pass, Block soil, BlockData soilData) {
        World world = pass.world();
        BlockCoord coord = new BlockCoord(soil.getX(), soil.getY() + 1, soil.getZ());
        Block plant = world.getBlockAt(coord.x(), coord.y(), coord.z());
        Ageable crop = plant.getBlockData() instanceof Ageable ageable ? ageable : null;
        Farmland farmland = soilData instanceof Farmland field ? field : null;
        if (crop == null && farmland == null) {
            return false;
        }
        if (!pass.conditions().greenhouse().covers(coord.x(), coord.y(), coord.z())
                && !pass.conditions().untouched().covers(soil.getX(), soil.getY(), soil.getZ())) {
            if (crop != null) {
                applyFrost(pass, plant, crop, coord);
            }
            if (farmland != null) {
                applyDrought(pass, soil, farmland);
            }
        }
        return true;
    }

    private void applyFrost(Pass pass, Block plant, Ageable crop, BlockCoord coord) {
        FarmingSettings farming = pass.conditions().farming();
        if (crop.getAge() == 0
                || !farming.isFrozen(plant.getType(),
                        pass.conditions().temperature().at(coord.x(), coord.y(), coord.z()))
                || plant.getLightFromBlocks() > MAX_BLOCK_LIGHT) {
            return;
        }
        int lost = SeasonalProbabilityModel.occurrences(
                farming.frostPerMinute() * pass.minutes(), random.getAsDouble());
        if (lost > 0) {
            crop.setAge(Math.max(0, crop.getAge() - lost));
            plant.setBlockData(crop, false);
        }
    }

    private void applyDrought(Pass pass, Block soil, Farmland farmland) {
        Conditions conditions = pass.conditions();
        if (!conditions.drought() || !conditions.farming().droughtDriesFarmland() || farmland.getMoisture() == 0) {
            return;
        }
        int lost = SeasonalProbabilityModel.occurrences(pass.minutes(), random.getAsDouble());
        if (lost > 0) {
            farmland.setMoisture(Math.max(0, farmland.getMoisture() - lost));
            soil.setBlockData(farmland, false);
        }
    }

    private static SurfaceKind classify(Block highest, BlockData data) {
        Material type = highest.getType();
        if (type == Material.WATER) {
            return data instanceof Levelled levelled && levelled.getLevel() == 0
                    ? SurfaceKind.WATER_SOURCE : SurfaceKind.OTHER;
        }
        if (type == Material.SNOW || type == Material.ICE) {
            // Either ours, and dealt with by its record, or someone else's and not ours to touch.
            return SurfaceKind.OTHER;
        }
        if (data instanceof Leaves leaves && !leaves.isPersistent()
                && BlockEffectType.fallenLeaf(type) != null) {
            // Persistent leaves were placed by a player; only natural ones are ours to drop.
            return SurfaceKind.DECIDUOUS_LEAVES;
        }
        return highest.isSolid() ? SurfaceKind.OPEN_SURFACE : SurfaceKind.OTHER;
    }

    /**
     * Whether magma, or a bubble column such as magma makes, touches this block from beside or below,
     * corners included. Magma is too dim for the light limit to keep ice away from it.
     */
    private static boolean isWarmedByMagma(World world, BlockCoord coord) {
        for (int x = coord.x() - 1; x <= coord.x() + 1; x++) {
            for (int z = coord.z() - 1; z <= coord.z() + 1; z++) {
                // Reading a block in an unloaded chunk would load it.
                if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                    continue;
                }
                for (int y = coord.y() - 1; y <= coord.y(); y++) {
                    Material type = world.getBlockAt(x, y, z).getType();
                    if (type == Material.MAGMA_BLOCK || type == Material.BUBBLE_COLUMN) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Like vanilla, water freezes inwards from an edge and not beside bright lights. Nor does it beside magma. */
    private boolean mayFreeze(World world, Block water, BlockCoord coord) {
        if (water.getLightFromBlocks() > MAX_BLOCK_LIGHT || isWarmedByMagma(world, coord)) {
            return false;
        }
        boolean atEdge = false;
        for (int[] side : SIDES) {
            atEdge |= world.getBlockAt(coord.x() + side[0], coord.y(), coord.z() + side[1]).getType()
                    != Material.WATER;
        }
        return atEdge && (settings.ice().freezeOceans()
                || !water.getBiome().getKey().getKey().contains("ocean"));
    }

    private void apply(Pass pass, Action action, Block block, BlockCoord coord) {
        World world = pass.world();
        ChunkRecord record = pass.record();
        switch (action.decision()) {
            case PLACE_SNOW -> {
                if (coord.y() + 1 >= world.getMaxHeight()) {
                    return;
                }
                BlockCoord aboveCoord = new BlockCoord(coord.x(), coord.y() + 1, coord.z());
                Block above = world.getBlockAt(aboveCoord.x(), aboveCoord.y(), aboveCoord.z());
                // A spot waiting for its leaf to regrow stays clear, or the leaf would be forgotten.
                if (above.getType() == Material.AIR && !isFallen(record, aboveCoord)
                        && !isUndone(pass, aboveCoord, BlockEffectType.SNOW)
                        && above.getLightFromBlocks() <= MAX_BLOCK_LIGHT && canHoldSnow.test(above)) {
                    above.setType(Material.SNOW);
                    record.put(aboveCoord, BlockEffectType.SNOW);
                    addSnow(above, aboveCoord, action.steps() - 1);
                }
            }
            case GROW_SNOW -> addSnow(block, coord, action.steps());
            case MELT_SNOW -> {
                Snow snow = (Snow) block.getBlockData();
                if (snow.getLayers() > action.steps()) {
                    snow.setLayers(snow.getLayers() - action.steps());
                    block.setBlockData(snow);
                } else {
                    block.setType(Material.AIR);
                    record.remove(coord);
                }
            }
            case FREEZE_WATER -> {
                if (mayFreeze(world, block, coord) && !isUndone(pass, coord, BlockEffectType.ICE)) {
                    block.setType(Material.ICE);
                    record.put(coord, BlockEffectType.ICE);
                }
            }
            case MELT_ICE -> {
                // setType's default block data for WATER is already a source (level 0).
                block.setType(Material.WATER);
                record.remove(coord);
            }
            case DROP_LEAF -> dropLeaf(pass, block, coord);
            case NONE -> {
                // nothing to do
            }
        }
    }

    private void addSnow(Block block, BlockCoord coord, int layers) {
        if (layers > 0 && block.getBlockData() instanceof Snow snow) {
            int target = BlockEffectModel.targetLayers(ColumnNoise.smooth(coord.x(), coord.z()), settings.snow());
            // Compared before adding, because a long absence can make layers very large.
            snow.setLayers(layers >= target - snow.getLayers() ? Math.max(target, snow.getLayers())
                    : snow.getLayers() + layers);
            block.setBlockData(snow);
        }
    }

    private void dropLeaf(Pass pass, Block leaf, BlockCoord coord) {
        World world = pass.world();
        ChunkRecord record = pass.record();
        BlockEffectType fallen = BlockEffectType.fallenLeaf(leaf.getType());
        if (world.getBlockAt(coord.x(), coord.y() + 1, coord.z()).getType() != Material.AIR
                || isUndone(pass, coord, fallen)) {
            // Snow lies on it, and would be left floating; or it must stay.
            return;
        }
        // Without physics, so the rest of the canopy does not start decaying.
        leaf.setType(Material.AIR, false);
        record.put(coord, fallen);

        if (random.getAsDouble() >= settings.leaves().litterChance()) {
            return;
        }
        int lowest = Math.max(world.getMinHeight() + 1, coord.y() - LITTER_SEARCH_DEPTH);
        for (int y = coord.y() - 1; y >= lowest; y--) {
            Block ground = world.getBlockAt(coord.x(), y, coord.z());
            Material type = ground.getType();
            if (type == Material.AIR || ground.getBlockData() instanceof Leaves) {
                continue;
            }
            BlockCoord litterCoord = new BlockCoord(coord.x(), y + 1, coord.z());
            Block litter = world.getBlockAt(litterCoord.x(), litterCoord.y(), litterCoord.z());
            if ((type == Material.GRASS_BLOCK || type == Material.DIRT || type == Material.COARSE_DIRT
                    || type == Material.PODZOL) && litter.getType() == Material.AIR
                    && record.get(litterCoord) == null
                    && !isUndone(pass, litterCoord, BlockEffectType.LEAF_LITTER)) {
                litter.setType(Material.LEAF_LITTER);
                record.put(litterCoord, BlockEffectType.LEAF_LITTER);
            }
            return;
        }
    }

    /** @return whether this spot is settled: regrown, taken by something else, or its tree is gone */
    private boolean regrowLeaf(Pass pass, BlockCoord coord, BlockEffectType type) {
        World world = pass.world();
        Season season = pass.conditions().season();
        Block spot = world.getBlockAt(coord.x(), coord.y(), coord.z());
        // Natural snow may lie here on high ground; the leaf replaces it.
        if (spot.getType() != Material.AIR && spot.getType() != Material.SNOW) {
            pass.record().remove(coord);
            return true;
        }
        boolean restoring = isUndone(pass, coord, type);
        if (!restoring && ((season != Season.SPRING && season != Season.SUMMER) || !regrowsNow(pass))) {
            return false;
        }
        int distance = UNSUPPORTED;
        for (BlockCoord neighbour : neighbours(coord)) {
            distance = Math.min(distance, support(world, neighbour));
        }
        if (distance >= UNSUPPORTED) {
            if ((restoring || season == Season.SUMMER) && !mayRegainSupport(world, coord)) {
                pass.record().remove(coord);
                return true;
            }
            return false;
        }
        spot.setType(type.material(), false);
        if (spot.getBlockData() instanceof Leaves leaves) {
            leaves.setPersistent(false);
            leaves.setDistance(distance);
            spot.setBlockData(leaves);
        }
        pass.record().remove(coord);
        return true;
    }

    /** Distance from a log a leaf would have if it hung on this neighbour. */
    private int support(World world, BlockCoord coord) {
        Block neighbour = world.getBlockAt(coord.x(), coord.y(), coord.z());
        if (isLog.test(neighbour.getType())) {
            return 1;
        }
        return neighbour.getBlockData() instanceof Leaves leaves
                ? Math.min(UNSUPPORTED, leaves.getDistance() + 1) : UNSUPPORTED;
    }

    /**
     * Whether an unsupported gap connects, through other gaps that are still to regrow, to a
     * living part of the tree or to a chunk that cannot be checked now. If not, the tree is gone.
     */
    private boolean mayRegainSupport(World world, BlockCoord gap) {
        Set<BlockCoord> seen = new HashSet<>(Set.of(gap));
        Deque<BlockCoord> queue = new ArrayDeque<>(seen);
        while (!queue.isEmpty()) {
            for (BlockCoord next : neighbours(queue.remove())) {
                if (!isLoaded(world, next) || support(world, next) < UNSUPPORTED) {
                    return true;
                }
                if (isFallen(world, next) && seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        return false;
    }

    private boolean regrowsNow(Pass pass) {
        return SeasonalProbabilityModel.occurrences(
                settings.leaves().regrowPerMinute() * pass.minutes(), random.getAsDouble()) > 0;
    }

    private void clearLitter(Pass pass, BlockCoord coord) {
        Block litter = pass.world().getBlockAt(coord.x(), coord.y(), coord.z());
        if (litter.getType() != Material.LEAF_LITTER) {
            pass.record().remove(coord);
        } else if (isUndone(pass, coord, BlockEffectType.LEAF_LITTER)
                || pass.conditions().season() != Season.AUTUMN && regrowsNow(pass)) {
            litter.setType(Material.AIR);
            pass.record().remove(coord);
        }
    }

    private static boolean isLoaded(World world, BlockCoord coord) {
        return world.isChunkLoaded(coord.x() >> 4, coord.z() >> 4);
    }

    private static List<BlockCoord> neighbours(BlockCoord c) {
        return List.of(new BlockCoord(c.x(), c.y() + 1, c.z()), new BlockCoord(c.x(), c.y() - 1, c.z()),
                new BlockCoord(c.x() + 1, c.y(), c.z()), new BlockCoord(c.x() - 1, c.y(), c.z()),
                new BlockCoord(c.x(), c.y(), c.z() + 1), new BlockCoord(c.x(), c.y(), c.z() - 1));
    }

    private static BlockCoord coordOf(Block block) {
        return new BlockCoord(block.getX(), block.getY(), block.getZ());
    }
}
