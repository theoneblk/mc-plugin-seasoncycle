package dev.example.seasoncycle.listener;

import dev.example.seasoncycle.TestConfig;
import dev.example.seasoncycle.config.PluginSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.service.SeasonView;
import dev.example.seasoncycle.worldcore.WorldLink;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Cow;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.MoistureChangeEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Gameplay rules with the shipped defaults, against mocked blocks and animals. */
class ListenersTest {

    private static final double PLAINS_WINTER = 0.1;
    private static final double PLAINS = 0.8;

    private final World world = mock(World.class);
    private Season season = Season.SPRING;
    private double temperature = PLAINS;
    private boolean drought;
    private double roll;
    private PluginSettings settings;
    private SeasonView view;
    private final WorldLink link = mock(WorldLink.class);
    private FarmingListener farming;

    @BeforeEach
    void setUp() throws Exception {
        settings = load(new File("src/main/resources/config.yml"), true);
        view = new SeasonView() {
            @Override
            public PluginSettings settings() {
                return settings;
            }

            @Override
            public Optional<Season> seasonIn(World w) {
                return Optional.of(season);
            }

            @Override
            public double temperatureAt(World w, int x, int y, int z) {
                return temperature;
            }

            @Override
            public boolean isDrought(World w) {
                return drought;
            }
        };
        farming = new FarmingListener(view, () -> roll, link);
        when(link.untouchedIn(world)).thenReturn((x, y, z) -> false);
        when(world.getName()).thenReturn("world");
        when(world.getMaxHeight()).thenReturn(320);
        Block air = block(Material.AIR, null);
        when(air.isPassable()).thenReturn(true);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(air);
    }

    private static PluginSettings load(File file, boolean blockEffects) throws Exception {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        config.set("block-effects.enabled", blockEffects);
        return TestConfig.load(config).settings();
    }

    /** block-effects.enabled is the master switch for drying farmland too. */
    @Test
    void farmlandIsRewettedInADroughtWhileBlockEffectsAreOff() throws Exception {
        drought = true;
        Farmland dry = mock(Farmland.class);
        Farmland wet = mock(Farmland.class);
        when(wet.getMoisture()).thenReturn(7);
        Block soil = block(Material.FARMLAND, dry);
        when(world.getHighestBlockYAt(anyInt(), anyInt())).thenReturn(64);

        MoistureChangeEvent on = new MoistureChangeEvent(soil, state(Material.FARMLAND, wet));
        farming.onMoistureChange(on);
        assertTrue(on.isCancelled());

        settings = load(new File("src/main/resources/config.yml"), false);
        MoistureChangeEvent off = new MoistureChangeEvent(soil, state(Material.FARMLAND, wet));
        farming.onMoistureChange(off);
        assertFalse(off.isCancelled());
    }

    private Block block(Material type, BlockData data) {
        Block block = mock(Block.class);
        when(block.getWorld()).thenReturn(world);
        when(block.getY()).thenReturn(64);
        when(block.getType()).thenReturn(type);
        when(block.getBlockData()).thenReturn(data);
        return block;
    }

    private static BlockState state(Material type, BlockData data) {
        BlockState state = mock(BlockState.class);
        when(state.getType()).thenReturn(type);
        when(state.getBlockData()).thenReturn(data);
        return state;
    }

    private static Ageable crop(Material type, int age) {
        Ageable crop = mock(Ageable.class);
        when(crop.getMaterial()).thenReturn(type);
        when(crop.getAge()).thenReturn(age);
        when(crop.getMaximumAge()).thenReturn(7);
        return crop;
    }

    private static ItemStack stack(Material type, int amount) {
        ItemStack stack = mock(ItemStack.class);
        when(stack.getType()).thenReturn(type);
        when(stack.getAmount()).thenReturn(amount);
        when(stack.getMaxStackSize()).thenReturn(64);
        return stack;
    }

    private static Item item(ItemStack stack) {
        Item item = mock(Item.class);
        when(item.getItemStack()).thenReturn(stack);
        return item;
    }

    private BlockGrowEvent grow(Block block, Material type, BlockData data) {
        BlockGrowEvent event = new BlockGrowEvent(block, state(type, data));
        farming.onBlockGrow(event);
        return event;
    }

    @Test
    void wheatStopsInAPlainsWinterExceptUnderGlass() {
        season = Season.WINTER;
        temperature = PLAINS_WINTER;
        Block field = block(Material.WHEAT, null);
        assertTrue(grow(field, Material.WHEAT, crop(Material.WHEAT, 3)).isCancelled());

        Block glass = block(Material.GLASS, null);
        when(world.getBlockAt(0, 68, 0)).thenReturn(glass);
        assertFalse(grow(field, Material.WHEAT, crop(Material.WHEAT, 3)).isCancelled());
    }

    private boolean boneMealUsed(Block block) {
        ItemStack meal = stack(Material.BONE_MEAL, 1);
        when(meal.clone()).thenReturn(meal);
        PlayerInteractEvent event = new PlayerInteractEvent(breeder, Action.RIGHT_CLICK_BLOCK, meal, block,
                BlockFace.UP, EquipmentSlot.HAND);
        farming.onBoneMeal(event);

        Directional facing = mock(Directional.class);
        when(facing.getFacing()).thenReturn(BlockFace.NORTH);
        Block dispenser = block(Material.DISPENSER, facing);
        when(dispenser.getRelative(BlockFace.NORTH)).thenReturn(block);
        BlockDispenseEvent dispense = new BlockDispenseEvent(dispenser, meal, new Vector());
        farming.onDispenseBoneMeal(dispense);
        assertEquals(event.useItemInHand() == Event.Result.DENY, dispense.isCancelled());
        return !dispense.isCancelled();
    }

    @Test
    void boneMealIsKeptWhereNothingWouldGrow() {
        Block field = block(Material.WHEAT, crop(Material.WHEAT, 3));
        assertTrue(boneMealUsed(field));
        season = Season.WINTER;
        temperature = PLAINS_WINTER;
        assertFalse(boneMealUsed(field));
        verify(link).showMessage(eq(breeder), eq("bone_meal"), any(Component.class));
        assertTrue(boneMealUsed(block(Material.WHEAT, crop(Material.WHEAT, 7))), "ripe: vanilla's business");
        assertTrue(boneMealUsed(block(Material.SWEET_BERRY_BUSH, crop(Material.SWEET_BERRY_BUSH, 1))));
        assertTrue(boneMealUsed(block(Material.GRASS_BLOCK, null)));

        Block glass = block(Material.GLASS, null);
        when(world.getBlockAt(0, 68, 0)).thenReturn(glass);
        assertTrue(boneMealUsed(field), "greenhouse");
        Block stone = block(Material.STONE, null);
        when(world.getBlockAt(0, 68, 0)).thenReturn(stone);
        assertFalse(boneMealUsed(field));
        when(link.isGreenhouse(eq(world), anyInt(), anyInt(), anyInt())).thenReturn(true);
        assertTrue(boneMealUsed(field), "tagged region");
    }

    @Test
    void theActionBarMessagesGoThroughTheLink() {
        farming = new FarmingListener(view, () -> roll, link);
        season = Season.WINTER;
        temperature = PLAINS_WINTER;
        assertFalse(boneMealUsed(block(Material.WHEAT, crop(Material.WHEAT, 3))));
        verify(link).showMessage(eq(breeder), eq("bone_meal"), any(Component.class));
        verify(breeder, never()).sendActionBar(any(Component.class));

        temperature = -0.1;
        roll = 0.4;
        when(world.getHighestBlockYAt(0, 0)).thenReturn(63);
        assertTrue(breed(new WildlifeBreedingListener(view, () -> roll, link)).isCancelled());
        verify(link).showMessage(eq(breeder), eq("breeding"), any(Component.class));
        verify(breeder, never()).sendActionBar(any(Component.class));
    }

    @Test
    void summerSometimesGrowsTwoStages() {
        season = Season.SUMMER;
        Ageable wheat = crop(Material.WHEAT, 3);
        roll = 0.9;
        grow(block(Material.WHEAT, null), Material.WHEAT, wheat);
        verify(wheat, never()).setAge(anyInt());
        roll = 0.1;
        grow(block(Material.WHEAT, null), Material.WHEAT, wheat);
        verify(wheat).setAge(4);
    }

    @Test
    void summerSometimesGrowsTwoCanesButNeverAFourth() {
        season = Season.SUMMER;
        Block top = block(Material.AIR, null);
        Block above = block(Material.AIR, null);
        Block cane = block(Material.SUGAR_CANE, null);
        Block sand = block(Material.SAND, null);
        when(top.getRelative(0, 1, 0)).thenReturn(above);
        when(top.getRelative(0, -1, 0)).thenReturn(cane);
        when(top.getRelative(0, -2, 0)).thenReturn(cane);
        grow(top, Material.SUGAR_CANE, crop(Material.SUGAR_CANE, 0));
        verify(above, never()).setType(any(), eq(false));

        when(top.getRelative(0, -2, 0)).thenReturn(sand);
        grow(top, Material.SUGAR_CANE, crop(Material.SUGAR_CANE, 0));
        verify(above).setType(Material.SUGAR_CANE, false);
    }

    private ItemStack harvest(Block block, Material type, BlockData data, Material drop) {
        ItemStack stack = stack(drop, 1);
        farming.onBreak(new BlockBreakEvent(block, mock(Player.class)));
        farming.onHarvest(new BlockDropItemEvent(block, state(type, data), mock(Player.class),
                List.of(item(stack(Material.WHEAT_SEEDS, 1)), item(stack))));
        return stack;
    }

    @Test
    void autumnGivesExtraFromRipeCropsOnly() {
        season = Season.AUTUMN;
        Block field = block(Material.WHEAT, null);
        for (BlockFace face : BlockFace.values()) {
            Block beside = block(Material.AIR, null);
            when(field.getRelative(face)).thenReturn(beside);
        }
        verify(harvest(field, Material.WHEAT, crop(Material.WHEAT, 7), Material.WHEAT)).setAmount(2);
        verify(harvest(field, Material.WHEAT, crop(Material.WHEAT, 6), Material.WHEAT), never()).setAmount(anyInt());
        verify(harvest(field, Material.SUGAR_CANE, crop(Material.SUGAR_CANE, 7), Material.SUGAR_CANE), never())
                .setAmount(anyInt());
        season = Season.SPRING;
        verify(harvest(field, Material.WHEAT, crop(Material.WHEAT, 7), Material.WHEAT), never()).setAmount(anyInt());
    }

    @Test
    void pumpkinsGiveExtraOnlyWhileOnTheirStem() {
        season = Season.AUTUMN;
        Directional stemData = mock(Directional.class);
        when(stemData.getFacing()).thenReturn(BlockFace.WEST);
        Block stem = block(Material.ATTACHED_PUMPKIN_STEM, stemData);
        Block air = block(Material.AIR, null);
        Block pumpkin = block(Material.PUMPKIN, null);
        when(pumpkin.getRelative(any(BlockFace.class))).thenReturn(air);
        verify(harvest(pumpkin, Material.PUMPKIN, null, Material.PUMPKIN), never()).setAmount(anyInt());

        when(pumpkin.getRelative(BlockFace.EAST)).thenReturn(stem);
        verify(harvest(pumpkin, Material.PUMPKIN, null, Material.PUMPKIN)).setAmount(2);
    }

    @Test
    void droughtStopsOpenFarmlandFromRewetting() {
        Farmland dry = mock(Farmland.class);
        Farmland wet = mock(Farmland.class);
        when(wet.getMoisture()).thenReturn(7);
        Block soil = block(Material.FARMLAND, dry);
        when(world.getHighestBlockYAt(0, 0)).thenReturn(65);
        assertFalse(moisten(soil, wet).isCancelled());
        drought = true;
        assertTrue(moisten(soil, wet).isCancelled());
        when(world.getHighestBlockYAt(0, 0)).thenReturn(70);
        assertFalse(moisten(soil, wet).isCancelled(), "under a roof");
        when(world.getHighestBlockYAt(0, 0)).thenReturn(65);
        when(link.untouchedIn(world)).thenReturn((x, y, z) -> y == 64);
        assertFalse(moisten(soil, wet).isCancelled(), "untouched");
    }

    private MoistureChangeEvent moisten(Block soil, Farmland wet) {
        MoistureChangeEvent event = new MoistureChangeEvent(soil, state(Material.FARMLAND, wet));
        farming.onMoistureChange(event);
        return event;
    }

    private final Cow mother = mock(Cow.class);
    private final Cow father = mock(Cow.class);
    private final Player breeder = mock(Player.class);
    private final Cow twin = mock(Cow.class);

    private EntityBreedEvent breed() {
        return breed(new WildlifeBreedingListener(view, () -> roll, link));
    }

    private EntityBreedEvent breed(WildlifeBreedingListener listener) {
        Cow calf = mock(Cow.class);
        when(calf.getType()).thenReturn(EntityType.COW);
        when(calf.copy()).thenReturn(twin);
        when(mother.getWorld()).thenReturn(world);
        when(mother.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        EntityBreedEvent event = new EntityBreedEvent(calf, mother, father, breeder, null, 1);
        listener.onEntityBreed(event);
        return event;
    }

    @Test
    void springSometimesBringsTwins() {
        when(world.getHighestBlockYAt(0, 0)).thenReturn(63);
        roll = 0.9;
        assertFalse(breed().isCancelled());
        verify(twin, never()).spawnAt(any(), any());
        roll = 0.1;
        assertFalse(breed().isCancelled());
        verify(twin).setBaby();
        verify(twin).spawnAt(any(), eq(CreatureSpawnEvent.SpawnReason.BREEDING));
    }

    @Test
    void coldStopsBreedingAndEndsTheAttemptUnlessSheltered() {
        season = Season.WINTER;
        temperature = -0.1;
        roll = 0.4;
        when(world.getHighestBlockYAt(0, 0)).thenReturn(63);
        assertTrue(breed().isCancelled());
        verify(mother).setLoveModeTicks(0);
        verify(father).setLoveModeTicks(0);

        when(world.getHighestBlockYAt(0, 0)).thenReturn(67);
        assertFalse(breed().isCancelled(), "a barn roof keeps the cold off");
    }

    private ItemStack fish() {
        ItemStack cod = stack(Material.COD, 1);
        FishHook hook = mock(FishHook.class);
        when(hook.getLocation()).thenReturn(new Location(world, 0, 62, 0));
        PlayerFishEvent event = mock(PlayerFishEvent.class);
        Item caught = item(cod);
        when(event.getState()).thenReturn(PlayerFishEvent.State.CAUGHT_FISH);
        when(event.getCaught()).thenReturn(caught);
        when(event.getHook()).thenReturn(hook);
        when(event.getPlayer()).thenReturn(breeder);
        new WinterFishingListener(view, () -> roll, type -> stack(type, 1)).onFish(event);
        return cod;
    }

    @Test
    void fishingIsBetterOnlyInAColdWinter() {
        verify(fish(), never()).setAmount(anyInt());
        season = Season.WINTER;
        verify(fish(), never()).setAmount(anyInt());
        temperature = PLAINS_WINTER;
        verify(fish()).setAmount(2);
        verify(world).dropItem(any(), any());
        roll = 0.9;
        verify(fish(), never()).setAmount(anyInt());
        assertEquals(Season.WINTER, season);
    }
}
