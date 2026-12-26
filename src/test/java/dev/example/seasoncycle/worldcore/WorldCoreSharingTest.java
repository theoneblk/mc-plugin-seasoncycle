package dev.example.seasoncycle.worldcore;

import dev.example.seasoncycle.TestConfig;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.SeasonChange;
import dev.example.seasoncycle.service.SeasonState;
import dev.example.seasoncycle.service.SeasonTemperatures;
import dev.example.worldcore.api.ApiVersion;
import dev.example.worldcore.api.HistoryEvent;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.Namespace;
import dev.example.worldcore.api.WorldCore;
import dev.example.worldcore.api.actionbar.ActionBar;
import dev.example.worldcore.testing.FakeWorldCore;
import dev.example.worldcore.testing.RecordingActionBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What SeasonCycle shares through WorldCore: history, the temperature query and the action bar. */
class WorldCoreSharingTest {

    private static final Key TEMPERATURE = new Key("seasoncycle", "temperature");
    private static final Key SEASON_CHANGED = new Key("seasoncycle", "season_changed");
    private static final Key BONE_MEAL = new Key("seasoncycle", "bone_meal");

    private final Plugin plugin = mock(Plugin.class);
    private final Server server = mock(Server.class);
    private final ServicesManager services = mock(ServicesManager.class);
    private final FakeWorldCore core = new FakeWorldCore();
    private final World world = mock(World.class);
    private final World nether = mock(World.class);
    private final UUID worldId = UUID.randomUUID();
    private final UUID netherId = UUID.randomUUID();
    private final Map<UUID, World> worlds = Map.of(worldId, world, netherId, nether);
    private final Player player = mock(Player.class);
    private final UUID playerId = UUID.randomUUID();
    private SeasonState state;
    private SeasonTemperatures temperatures;

    @BeforeEach
    void setUp() throws Exception {
        when(plugin.getName()).thenReturn("SeasonCycle");
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        when(server.getServicesManager()).thenReturn(services);
        when(server.getWorld(any(UUID.class))).thenAnswer(call -> worlds.get(call.getArgument(0)));
        when(services.load(WorldCore.class)).thenReturn(core);

        state = new SeasonState(TestConfig.load(
                YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"))).settings());
        when(world.getUID()).thenReturn(worldId);
        when(world.getName()).thenReturn("world");
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        when(nether.getUID()).thenReturn(netherId);
        when(nether.getName()).thenReturn("world_nether");
        when(nether.getEnvironment()).thenReturn(World.Environment.NETHER);
        state.registerIfNeeded(world);
        state.registerIfNeeded(nether);
        temperatures = new SeasonTemperatures(worlds::get, state);

        when(player.getUniqueId()).thenReturn(playerId);
    }

    private WorldLink connected() {
        return WorldLink.connect(plugin, temperatures::at);
    }

    private SeasonChange advanceUntilChange() {
        for (int day = 0; day < 1_000; day++) {
            Optional<SeasonChange> change = state.calendars().advanceDayChange(worldId);
            if (change.isPresent()) {
                return change.get();
            }
        }
        throw new AssertionError("no season change within 1000 days");
    }

    private List<HistoryEvent> history() {
        return core.history(worldId, 10).join();
    }

    @Test
    void aDayAdvanceIsRecordedWithTheSeasonItLeft() {
        state.calendars().setSeason(worldId, Season.WINTER, 0);
        SeasonChange change = advanceUntilChange();
        assertEquals(new SeasonChange(Season.WINTER, Season.SPRING), change);

        connected().seasonChanged(world, change.from(), change.to());

        HistoryEvent event = history().getFirst();
        assertEquals(SEASON_CHANGED, event.type());
        assertEquals("winter -> spring", event.detail());
        assertEquals(worldId, event.target());
        assertTrue(Math.abs(System.currentTimeMillis() - event.at()) < 60_000L, "recorded now");
        assertEquals(worldId + ":" + event.at(), event.idempotencyKey());
    }

    @Test
    void aForcedChangeIsRecordedWithThePreviousSeason() {
        state.calendars().setSeason(worldId, Season.WINTER, 0);
        SeasonChange change = state.calendars().forceSeason(worldId, Season.SPRING, 0).orElseThrow();
        assertEquals(new SeasonChange(Season.WINTER, Season.SPRING), change);

        connected().seasonChanged(world, change.from(), change.to());

        assertEquals("winter -> spring", history().getFirst().detail());
    }

    @Test
    void theTemperatureQueryEqualsTheTemperatureOfATrackedWorld() {
        connected();
        OptionalDouble temperature = core.query(TEMPERATURE, worldId, 10, 64, 10);
        assertEquals(OptionalDouble.of(state.temperatureAt(world, 10, 64, 10)), temperature);
        assertEquals(temperature, core.query(WorldCore.TEMPERATURE, worldId, 10, 64, 10), "shared key");
    }

    @Test
    void theTemperatureQueryIsEmptyWhereSeasonCycleDoesNotTrackTheWorld() {
        connected();
        assertTrue(core.query(TEMPERATURE, netherId, 10, 64, 10).isEmpty(), "untracked world");
        assertTrue(core.query(TEMPERATURE, UUID.randomUUID(), 10, 64, 10).isEmpty(), "unknown world");
    }

    @Test
    void theTemperatureQueryIsEmptyForAnUnloadedChunk() {
        when(world.isChunkLoaded(0, 0)).thenReturn(false);
        connected();
        assertTrue(core.query(TEMPERATURE, worldId, 5, 64, 5).isEmpty());
    }

    @Test
    void theMessageIsHandedToTheLinkWithItsKind() {
        WorldLink link = mock(WorldLink.class);
        Component text = Component.text("It is too cold for this to grow here.");
        link.showMessage(player, "bone_meal", text);
        verify(link).showMessage(player, "bone_meal", text);
    }

    @Test
    void theWorldLinkShowsTheMessageOnTheSharedActionBar() {
        Component text = Component.text("It is too cold for this to grow here.");
        connected().showMessage(player, "bone_meal", text);

        RecordingActionBar.Shown shown = core.actionBar().shown().getFirst();
        assertEquals(BONE_MEAL, shown.id());
        assertEquals(playerId, shown.player());
        assertEquals(text, shown.text());
        assertEquals(ActionBar.NORMAL, shown.priority());
    }

    @Test
    void aWorldCoreFailureDoesNotEscapeAnyPublishingMethod() {
        Logger logger = mock(Logger.class);
        when(plugin.getLogger()).thenReturn(logger);
        WorldCore broken = mock(WorldCore.class);
        Namespace namespace = mock(Namespace.class);
        ActionBar bar = mock(ActionBar.class);
        when(services.load(WorldCore.class)).thenReturn(broken);
        when(broken.apiVersion()).thenReturn(ApiVersion.CURRENT);
        when(broken.claim(plugin)).thenReturn(namespace);
        when(broken.actionBar()).thenReturn(bar);
        IllegalStateException failure = new IllegalStateException("WorldCore is shutting down");
        doThrow(failure).when(namespace).setProperty(any(), any(), any());
        doThrow(failure).when(namespace).record(any());
        doThrow(failure).when(bar).show(any(), any(), any(), anyInt());

        WorldLink link = connected();
        Component text = Component.text("message");
        assertDoesNotThrow(() -> link.publishSeason(world, Optional.of(Season.SPRING)));
        assertDoesNotThrow(() -> link.seasonChanged(world, Season.WINTER, Season.SPRING));
        assertDoesNotThrow(() -> link.showMessage(player, "bone_meal", text));

        // One log per kind of failure, so repeating them logs nothing more.
        verify(logger, times(3)).log(eq(Level.WARNING), anyString(), any(Throwable.class));
        link.publishSeason(world, Optional.of(Season.SPRING));
        link.seasonChanged(world, Season.WINTER, Season.SPRING);
        link.showMessage(player, "bone_meal", text);
        verify(logger, times(3)).log(eq(Level.WARNING), anyString(), any(Throwable.class));
    }
}
