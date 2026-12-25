package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.BlockCoord;
import dev.example.seasoncycle.domain.BlockEffectSettings;
import dev.example.seasoncycle.domain.BlockEffectType;
import dev.example.seasoncycle.domain.FarmingSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.TemperatureRange;
import dev.example.seasoncycle.listener.BlockOwnershipListener;
import org.bukkit.Material;
import org.bukkit.event.world.WorldUnloadEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class BlockEffectEngineTest {

    private static final double COLD = 0.0;
    private static final double WARM = 0.8;

    private final FakeWorld fake = new FakeWorld();
    /** Every roll succeeds, so one pass does everything it may. */
    private BlockEffectEngine engine = engine();
    private long now = 5000;
    private BlockEffectEngine.Area untouched = (x, y, z) -> false;

    private static BlockEffectEngine engine() {
        return new BlockEffectEngine(new BlockEffectSettings(true,
            new BlockEffectSettings.Snow(true, 0.15, 4, 1, true),
            new BlockEffectSettings.Ice(true, 0.05, 1, true),
            new BlockEffectSettings.Leaves(true, 1, 1, 1, 1)),
            block -> true, type -> type == Material.OAK_LOG, () -> 0.0);
    }

    private void pass(Season season, double temperature, boolean storming, boolean drought,
            boolean greenhouse) {
        now += 1200;
        engine.tick(fake.world, new BlockEffectEngine.Conditions(season, storming, drought, now,
                (x, y, z) -> temperature, (x, y, z) -> greenhouse, untouched, new FarmingSettings(Map.of(),
                        Map.of(Material.WHEAT, new TemperatureRange(0.15, 0.5, 1.5, 2.6)), 1.0,
                        12, 1.0, true, Map.of())));
    }

    private void pass(Season season, double temperature, boolean storming) {
        pass(season, temperature, storming, false, false);
    }

    private void own(int y, BlockEffectType type) {
        own(5, y, 5, type);
    }

    /** Records a change of ours in the chunk, as an earlier pass would have. */
    private void own(int x, int y, int z, BlockEffectType type) {
        ChunkRecord record = new ChunkRecord(fake.chunk);
        record.put(new BlockCoord(x, y, z), type);
        record.save();
    }

    @Test
    void neverRevertsABlockThatReplacedOurSnowOrIce() {
        fake.set(5, 64, 5, Material.CHEST, 0);
        own(64, BlockEffectType.SNOW);
        pass(Season.SPRING, WARM, false);
        assertEquals(Material.CHEST, fake.type(5, 64, 5));

        fake.set(5, 64, 5, Material.OAK_PLANKS, 0);
        own(64, BlockEffectType.ICE);
        pass(Season.SPRING, WARM, false);
        assertEquals(Material.OAK_PLANKS, fake.type(5, 64, 5));
    }

    @Test
    void leavesSnowAloneOnceAPlayerHasPlacedOverIt() {
        fake.set(5, 64, 5, Material.SNOW, 2);
        own(64, BlockEffectType.SNOW);
        engine.forget(fake.block(5, 64, 5));
        pass(Season.SPRING, WARM, false);
        assertEquals(2, fake.cell(5, 64, 5).value());
    }

    @Test
    void snowBuildsInAStormAndMeltsLayerByLayer() {
        fake.set(5, 63, 5, Material.STONE, 0);
        pass(Season.WINTER, COLD, false);
        assertEquals(Material.AIR, fake.type(5, 64, 5));
        for (int i = 0; i < 10; i++) {
            pass(Season.WINTER, COLD, true);
        }
        int depth = fake.cell(5, 64, 5).value();
        assertTrue(depth >= 1 && depth <= 4, "depth " + depth);
        for (int i = 0; i < depth; i++) {
            assertEquals(Material.SNOW, fake.type(5, 64, 5));
            pass(Season.SPRING, WARM, false);
        }
        assertEquals(Material.AIR, fake.type(5, 64, 5));
    }

    @Test
    void waterFreezesFromTheEdgeAndThaws() {
        for (int x = 4; x <= 6; x++) {
            for (int z = 4; z <= 6; z++) {
                fake.set(x, 63, z, Material.WATER, 0);
            }
        }
        pass(Season.WINTER, COLD, false);
        assertEquals(Material.ICE, fake.type(4, 63, 5));
        for (int i = 0; i < 3; i++) {
            pass(Season.WINTER, COLD, false);
        }
        assertEquals(Material.ICE, fake.type(5, 63, 5));
        pass(Season.SPRING, WARM, false);
        assertEquals(Material.WATER, fake.type(5, 63, 5));
    }

    @Test
    void waterBesideOrAboveMagmaDoesNotFreeze() {
        fake.set(5, 63, 5, Material.WATER, 0);
        fake.set(6, 62, 6, Material.MAGMA_BLOCK, 0);
        fake.set(9, 63, 9, Material.WATER, 0);
        fake.set(10, 63, 9, Material.BUBBLE_COLUMN, 0);
        fake.set(13, 63, 13, Material.WATER, 0);
        pass(Season.WINTER, COLD, false);
        assertEquals(Material.WATER, fake.type(5, 63, 5));
        assertEquals(Material.WATER, fake.type(9, 63, 9));
        assertEquals(Material.ICE, fake.type(13, 63, 13));
    }

    @Test
    void ourIceBesideMagmaThawsEvenInWinter() {
        fake.set(5, 63, 5, Material.ICE, 0);
        own(63, BlockEffectType.ICE);
        fake.set(5, 62, 5, Material.MAGMA_BLOCK, 0);
        pass(Season.WINTER, COLD, false);
        assertEquals(Material.WATER, fake.type(5, 63, 5));
        assertTrue(new ChunkRecord(fake.chunk).blocks().isEmpty());
    }

    @Test
    void canopyLosesOneLeafPerColumnAndRegrowsItInSpring() {
        tree();
        for (int i = 0; i < 5; i++) {
            pass(Season.AUTUMN, WARM, false);
        }
        assertEquals(Material.AIR, fake.type(5, 71, 5));
        assertEquals(Material.OAK_LEAVES, fake.type(5, 70, 5), "only the top leaf falls");
        assertEquals(Material.LEAF_LITTER, fake.type(5, 64, 5));

        pass(Season.SPRING, WARM, false);
        assertEquals(new FakeWorld.Cell(Material.OAK_LEAVES, 2, false), fake.cell(5, 71, 5));
        assertEquals(Material.AIR, fake.type(5, 64, 5), "litter is gone");
    }

    @Test
    void leavesOfAFelledTreeNeverComeBack() {
        tree();
        pass(Season.AUTUMN, WARM, false);
        fake.set(5, 70, 5, Material.AIR, 0);
        fake.set(6, 70, 5, Material.AIR, 0);
        pass(Season.SPRING, WARM, false);
        pass(Season.SUMMER, WARM, false);
        fake.set(5, 70, 5, Material.OAK_LEAVES, 1);
        pass(Season.SPRING, WARM, false);
        assertEquals(Material.AIR, fake.type(5, 71, 5));
    }

    @Test
    void leavesDecayingBesideAThinnedSpotRegrowToo() {
        tree();
        pass(Season.AUTUMN, WARM, false);
        engine.recordDecay(fake.block(5, 70, 5));
        fake.set(5, 70, 5, Material.AIR, 0);
        pass(Season.SPRING, WARM, false);
        pass(Season.SPRING, WARM, false);
        assertEquals(Material.OAK_LEAVES, fake.type(5, 70, 5));
        assertEquals(Material.OAK_LEAVES, fake.type(5, 71, 5));
    }

    /** Such as in a chunk nobody visited in spring, whatever order its gaps are looked at in. */
    @Test
    void leavesThatHoldEachOtherUpAllRegrowInSummer() {
        fake.set(4, 70, 5, Material.OAK_LOG, 0);
        for (int x = 5; x <= 10; x++) {
            own(x, 70, 5, BlockEffectType.LEAF_OAK);
        }
        for (int i = 0; i < 6; i++) {
            pass(Season.SUMMER, WARM, false);
        }
        for (int x = 5; x <= 10; x++) {
            assertEquals(new FakeWorld.Cell(Material.OAK_LEAVES, x - 4, false), fake.cell(x, 70, 5));
        }
    }

    @Test
    void connectedGapsOfAFelledTreeAreForgottenTogether() {
        for (int x = 5; x <= 10; x++) {
            own(x, 70, 5, BlockEffectType.LEAF_OAK);
        }
        pass(Season.SUMMER, WARM, false);
        assertTrue(new ChunkRecord(fake.chunk).blocks().isEmpty());
    }

    /** Looking up the biome of every column of every forest on every pass adds up. */
    @Test
    void aCanopyThatCannotChangeIsNotMeasured() {
        fake.set(5, 71, 5, Material.OAK_LEAVES, 2);
        int[] lookups = {0};
        for (Season season : List.of(Season.SUMMER, Season.AUTUMN)) {
            now += 1200;
            engine.tick(fake.world, new BlockEffectEngine.Conditions(season, false, false, now,
                    (x, y, z) -> {
                        lookups[0]++;
                        return WARM;
                    }, (x, y, z) -> false, untouched,
                    new FarmingSettings(Map.of(), Map.of(), 1.0, 12, 1.0, true, Map.of())));
            assertEquals(season == Season.SUMMER ? 0 : 1, lookups[0], season.toString());
        }
        assertEquals(Material.AIR, fake.type(5, 71, 5), "leaves still fall in autumn");
    }

    /** Block updates at the border would make the server load or generate the chunk beyond it. */
    @Test
    void theRimOfTheLoadedAreaWaitsForItsNeighboursAndThenCatchesUp() {
        for (int z = 0; z < 16; z++) {
            fake.set(15, 63, z, Material.STONE, 0);
        }
        fake.neighboursLoaded = false;
        pass(Season.WINTER, COLD, true);
        assertEquals(Material.AIR, fake.type(15, 64, 5));
        fake.neighboursLoaded = true;
        pass(Season.WINTER, COLD, true);
        assertEquals(Material.SNOW, fake.type(15, 64, 5));
    }

    @Test
    void bareGroundInDryWeatherCostsNoTemperatureLookup() {
        fake.set(5, 63, 5, Material.STONE, 0);
        engine.tick(fake.world, new BlockEffectEngine.Conditions(Season.WINTER, false, false, now,
                (x, y, z) -> x == 5 && z == 5 ? fail("looked up") : COLD,
                (x, y, z) -> false, untouched, new FarmingSettings(Map.of(), Map.of(), 1, 12, 0, true, Map.of())));
    }

    /** A world unloaded without saving goes back to its old state, records included. */
    @Test
    void aWorldThatLoadsAgainIsReadAfresh() {
        fake.set(5, 63, 5, Material.STONE, 0);
        pass(Season.WINTER, COLD, true);
        assertEquals(Material.SNOW, fake.type(5, 64, 5));
        new BlockOwnershipListener(engine).onWorldUnload(new WorldUnloadEvent(fake.world));
        int reads = fake.chunkReads;
        engine.forget(fake.block(1, 64, 1));
        assertTrue(fake.chunkReads > reads, "cached records must not outlive the world");
    }

    private void tree() {
        fake.set(5, 63, 5, Material.GRASS_BLOCK, 0);
        fake.set(5, 70, 5, Material.OAK_LEAVES, 1);
        fake.set(5, 71, 5, Material.OAK_LEAVES, 2);
        fake.set(6, 70, 5, Material.OAK_LOG, 0);
    }

    @Test
    void frostSetsBackExposedCropsButNotGreenhouses() {
        fake.set(5, 63, 5, Material.FARMLAND, 7);
        fake.set(5, 64, 5, Material.WHEAT, 7);
        pass(Season.WINTER, WARM, false);
        assertEquals(7, fake.cell(5, 64, 5).value());
        pass(Season.WINTER, COLD, false, false, true);
        assertEquals(7, fake.cell(5, 64, 5).value());
        for (int i = 0; i < 10; i++) {
            pass(Season.WINTER, COLD, false);
        }
        assertEquals(new FakeWorld.Cell(Material.WHEAT, 0, false), fake.cell(5, 64, 5));
    }

    @Test
    void anUntouchedPlaceGetsNoSnowIceFrostOrDrought() {
        untouched = (x, y, z) -> y <= 63; // the box ends at the ground, and snow would lie on it
        fake.set(5, 63, 5, Material.STONE, 0);
        fake.set(7, 63, 7, Material.WATER, 0);
        fake.set(9, 63, 9, Material.FARMLAND, 7);
        fake.set(9, 64, 9, Material.WHEAT, 7);
        pass(Season.WINTER, COLD, true, true, false);
        assertEquals(Material.AIR, fake.type(5, 64, 5));
        assertEquals(Material.WATER, fake.type(7, 63, 7));
        assertEquals(7, fake.cell(9, 63, 9).value());
        assertEquals(7, fake.cell(9, 64, 9).value());

        untouched = (x, y, z) -> false;
        pass(Season.WINTER, COLD, true, true, false);
        assertEquals(Material.SNOW, fake.type(5, 64, 5));
        assertEquals(Material.ICE, fake.type(7, 63, 7));
        assertTrue(fake.cell(9, 63, 9).value() < 7);
        assertTrue(fake.cell(9, 64, 9).value() < 7);
    }

    @Test
    void taggingAPlaceUndoesWhatTheSeasonDidThere() {
        fake.set(5, 64, 5, Material.SNOW, 3);
        own(64, BlockEffectType.SNOW);
        fake.set(7, 63, 7, Material.ICE, 0);
        own(7, 63, 7, BlockEffectType.ICE);
        fake.set(9, 64, 9, Material.SNOW, 3); // not ours
        untouched = (x, y, z) -> true;
        pass(Season.WINTER, COLD, true);

        assertEquals(Material.AIR, fake.type(5, 64, 5));
        assertEquals(Material.WATER, fake.type(7, 63, 7));
        assertEquals(Material.SNOW, fake.type(9, 64, 9));
    }

    @Test
    void leavesStayAndRegrowInAnUntouchedPlace() {
        tree();
        pass(Season.AUTUMN, WARM, false);
        assertEquals(Material.AIR, fake.type(5, 71, 5));

        untouched = (x, y, z) -> true;
        pass(Season.AUTUMN, WARM, false);
        pass(Season.AUTUMN, WARM, false);
        assertEquals(Material.OAK_LEAVES, fake.type(5, 71, 5));
        assertEquals(Material.AIR, fake.type(5, 64, 5), "litter");
    }

    @Test
    void droughtDriesFarmland() {
        fake.set(5, 63, 5, Material.FARMLAND, 2);
        fake.set(5, 64, 5, Material.WHEAT, 3);
        pass(Season.SUMMER, WARM, false);
        assertEquals(2, fake.cell(5, 63, 5).value());
        for (int i = 0; i < 5; i++) {
            pass(Season.SUMMER, WARM, false, true, false);
        }
        assertEquals(0, fake.cell(5, 63, 5).value());
        assertEquals(3, fake.cell(5, 64, 5).value());
    }

    @Test
    void coveredSnowStillMelts() {
        fake.set(5, 63, 5, Material.STONE, 0);
        pass(Season.WINTER, COLD, true);
        assertEquals(Material.SNOW, fake.type(5, 64, 5));
        fake.set(5, 70, 5, Material.OAK_LEAVES, 1);
        for (int i = 0; i < 5; i++) {
            pass(Season.SPRING, WARM, false);
        }
        assertEquals(Material.AIR, fake.type(5, 64, 5));
        assertEquals(Material.OAK_LEAVES, fake.type(5, 70, 5));
    }

    @Test
    void recordsLiveInTheChunkAndSurviveARestart() {
        fake.set(5, 63, 5, Material.STONE, 0);
        pass(Season.WINTER, COLD, true);
        assertEquals(Material.SNOW, fake.type(5, 64, 5));

        engine = engine();
        for (int i = 0; i < 5; i++) {
            pass(Season.SPRING, WARM, false);
        }
        assertEquals(Material.AIR, fake.type(5, 64, 5));
        assertTrue(fake.chunkData.isEmpty(), "nothing is left behind once everything is reverted");
    }

    @Test
    void blockEventsInAChunkReadItsRecordsOnce() {
        fake.set(5, 63, 5, Material.STONE, 0);
        pass(Season.WINTER, COLD, true);
        assertFalse(fake.chunkData.isEmpty());

        engine = engine();
        int reads = fake.chunkReads;
        engine.forget(fake.block(1, 64, 1));
        engine.forget(fake.block(2, 64, 2));
        engine.forget(fake.block(3, 64, 3));
        assertEquals(1, fake.chunkReads - reads, "the chunk's records are decoded once, not per event");
    }

    @Test
    void unloadingAChunkDropsItsCachedRecords() {
        fake.set(5, 63, 5, Material.STONE, 0);
        pass(Season.WINTER, COLD, true);
        engine = engine();
        engine.forget(fake.block(1, 64, 1));
        engine.unload(fake.chunk);
        int reads = fake.chunkReads;
        engine.forget(fake.block(2, 64, 2));
        assertEquals(1, fake.chunkReads - reads, "a reloaded chunk is read from its data again");
    }

    @Test
    void everyRecordTypeAndHeightIsStoredExactly() {
        ChunkRecord record = new ChunkRecord(fake.chunk);
        for (BlockEffectType type : BlockEffectType.values()) {
            assertEquals(type, BlockEffectType.byId(type.id()));
            record.put(new BlockCoord(type.id(), -64, 15), type);
            record.put(new BlockCoord(15, 319, type.id()), type);
        }
        record.save();
        assertEquals(14, record.blocks().size());
        assertEquals(record.blocks(), new ChunkRecord(fake.chunk).blocks());
    }

    @Test
    void chunksAreNotRewrittenWhenNothingChanges() {
        fake.set(5, 63, 5, Material.STONE, 0);
        pass(Season.WINTER, COLD, true);
        int writes = fake.chunkWrites;
        pass(Season.WINTER, COLD, false);
        pass(Season.WINTER, COLD, false);
        assertEquals(writes, fake.chunkWrites);
    }

    @Test
    void aChunkCatchesUpOnTheTimeItWasAway() {
        fake.set(5, 64, 5, Material.SNOW, 4);
        own(64, BlockEffectType.SNOW);
        pass(Season.WINTER, COLD, false);
        engine.unload(fake.chunk);
        engine = engine();
        now += 12_000;
        pass(Season.SPRING, WARM, false);
        assertEquals(Material.AIR, fake.type(5, 64, 5), "four layers go in one pass");
    }

    /** The server disables plugins before it saves chunks, so no unload event follows. */
    @Test
    void aRestartDoesNotReplayTimeThatAlreadyPassed() {
        fake.set(5, 63, 5, Material.STONE, 0);
        fake.set(5, 64, 5, Material.SNOW, 8);
        own(64, BlockEffectType.SNOW);
        pass(Season.WINTER, COLD, false);
        engine.unload(fake.chunk);
        for (int i = 0; i < 10; i++) {
            pass(Season.WINTER, COLD, false);
        }
        engine.suspend(fake.world);
        engine = engine();
        pass(Season.SPRING, WARM, false);
        assertEquals(7, fake.cell(5, 64, 5).value(), "one minute passed, so one layer melts");
    }

    @Test
    void aCrashDoesNotReplayTimeEither() {
        fake.set(5, 63, 5, Material.STONE, 0);
        fake.set(5, 64, 5, Material.SNOW, 8);
        own(64, BlockEffectType.SNOW);
        pass(Season.WINTER, COLD, false);
        engine.unload(fake.chunk);
        for (int i = 0; i < 10; i++) {
            pass(Season.WINTER, COLD, false);
        }
        engine = engine();
        pass(Season.SPRING, WARM, false);
        assertEquals(7, fake.cell(5, 64, 5).value());
    }

    /** A chunk with only crops has no record to keep the time in. */
    @Test
    void reloadingAChunkOverAndOverDoesNotSpeedUpFrost() {
        fake.set(5, 63, 5, Material.FARMLAND, 7);
        fake.set(5, 64, 5, Material.WHEAT, 7);
        pass(Season.WINTER, COLD, false);
        assertEquals(6, fake.cell(5, 64, 5).value());
        now -= 1200;
        for (int i = 0; i < 20; i++) {
            engine.unload(fake.chunk);
            pass(Season.WINTER, COLD, false);
            now -= 1200;
        }
        assertEquals(6, fake.cell(5, 64, 5).value(), "no time has passed");
        engine.unload(fake.chunk);
        now += 100_000;
        pass(Season.WINTER, COLD, false);
        assertEquals(5, fake.cell(5, 64, 5).value(), "a long absence still counts as one minute");
    }

    @Test
    void driftsKeepGrowingAfterTheFirstLayer() {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                fake.set(x, 63, z, Material.STONE, 0);
            }
        }
        for (int i = 0; i < 10; i++) {
            pass(Season.WINTER, COLD, true);
        }
        int deepest = 0;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                deepest = Math.max(deepest, fake.cell(x, 64, z).value());
            }
        }
        assertTrue(deepest > 1, "deepest drift " + deepest);
    }

    @Test
    void snowUnderARoofDoesNotGrow() {
        fake.set(5, 63, 5, Material.STONE, 0);
        fake.set(5, 64, 5, Material.SNOW, 1);
        fake.set(5, 70, 5, Material.STONE, 0);
        own(64, BlockEffectType.SNOW);
        for (int i = 0; i < 10; i++) {
            pass(Season.WINTER, COLD, true);
        }
        assertEquals(1, fake.cell(5, 64, 5).value());
    }

    @Test
    void aLeafUnderSnowStaysSoTheSnowIsNotLeftFloating() {
        tree();
        fake.set(5, 72, 5, Material.SNOW, 1);
        pass(Season.AUTUMN, WARM, false);
        assertEquals(Material.OAK_LEAVES, fake.type(5, 71, 5));
    }

    /** Every chance is 0, to show that the cleanup does not wait for one. */
    private void turnOff() {
        engine.updateSettings(new BlockEffectSettings(false,
                new BlockEffectSettings.Snow(true, 0.15, 4, 0, true),
                new BlockEffectSettings.Ice(true, 0.05, 0, true),
                new BlockEffectSettings.Leaves(true, 0, 1, 0, 1)));
    }

    @Test
    void turningEffectsOffRemovesOurSnowAndIceEvenInAColdStorm() {
        fake.set(5, 64, 5, Material.SNOW, 4);
        own(64, BlockEffectType.SNOW);
        fake.set(5, 60, 5, Material.ICE, 0);
        own(60, BlockEffectType.ICE);
        turnOff();
        pass(Season.WINTER, COLD, true);
        assertEquals(Material.AIR, fake.type(5, 64, 5));
        assertEquals(Material.WATER, fake.type(5, 60, 5));
        assertTrue(new ChunkRecord(fake.chunk).blocks().isEmpty());
    }

    @Test
    void turningEffectsOffRegrowsLeavesAndClearsLitterInAnySeason() {
        tree();
        pass(Season.AUTUMN, WARM, false);
        assertEquals(Material.AIR, fake.type(5, 71, 5));
        assertEquals(Material.LEAF_LITTER, fake.type(5, 64, 5));
        turnOff();
        pass(Season.AUTUMN, WARM, false);
        assertEquals(Material.OAK_LEAVES, fake.type(5, 71, 5));
        assertEquals(Material.AIR, fake.type(5, 64, 5));
        assertTrue(new ChunkRecord(fake.chunk).blocks().isEmpty());
    }

    @Test
    void turningEffectsOffTouchesNothingThatIsNotOurs() {
        fake.set(5, 64, 5, Material.SNOW, 3);
        fake.set(7, 64, 5, Material.CHEST, 0);
        own(7, 64, 5, BlockEffectType.SNOW);
        turnOff();
        pass(Season.SUMMER, WARM, true);
        assertEquals(Material.SNOW, fake.type(5, 64, 5));
        assertEquals(3, fake.cell(5, 64, 5).value());
        assertEquals(Material.CHEST, fake.type(7, 64, 5));
    }

    @Test
    void turningEffectsOffDoesNotRegrowAFelledTree() {
        tree();
        pass(Season.AUTUMN, WARM, false);
        fake.set(5, 70, 5, Material.AIR, 0);
        fake.set(6, 70, 5, Material.AIR, 0);
        turnOff();
        pass(Season.WINTER, WARM, false);
        assertEquals(Material.AIR, fake.type(5, 71, 5));
        assertTrue(new ChunkRecord(fake.chunk).blocks().isEmpty());
    }

    @Test
    void turningEffectsOffMakesNoNewChanges() {
        tree();
        turnOff();
        pass(Season.AUTUMN, COLD, true);
        assertEquals(Material.OAK_LEAVES, fake.type(5, 71, 5));
        assertEquals(Material.AIR, fake.type(5, 72, 5));
    }

    /** The same season must look the same whether a chunk gets many short turns or few long ones. */
    @Test
    void busyServersGetTheSameAutumn() {
        int quiet = fallenAfterAutumn(163);
        int busy = fallenAfterAutumn(14);
        assertTrue(quiet > 90 && quiet < 160, "about half of 256 columns, was " + quiet);
        assertEquals(quiet, busy, 25);
    }

    private static int fallenAfterAutumn(int turns) {
        Random random = new Random(7);
        FakeWorld forest = new FakeWorld();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                forest.set(x, 70, z, Material.OAK_LEAVES, 1);
            }
        }
        BlockEffectEngine real = new BlockEffectEngine(new BlockEffectSettings(true,
                new BlockEffectSettings.Snow(true, 0.15, 4, 0.4, true),
                new BlockEffectSettings.Ice(true, 0.05, 0.4, false),
                new BlockEffectSettings.Leaves(true, 0.03, 0.5, 0.07, 0.3)),
                block -> true, type -> false, random::nextDouble);
        int season = 6 * 24_000;
        for (int turn = 1; turn <= turns; turn++) {
            real.tick(forest.world, new BlockEffectEngine.Conditions(Season.AUTUMN, false, false,
                    (long) season * turn / turns, (x, y, z) -> WARM,
                    (x, y, z) -> false, (x, y, z) -> false, new FarmingSettings(Map.of(), Map.of(), 1, 12, 0, true, Map.of())));
        }
        int fallen = 0;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                fallen += forest.type(x, 70, z) == Material.AIR ? 1 : 0;
            }
        }
        return fallen;
    }
}
