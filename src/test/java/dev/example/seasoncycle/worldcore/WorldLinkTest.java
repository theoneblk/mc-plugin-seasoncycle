package dev.example.seasoncycle.worldcore;

import dev.example.seasoncycle.TestConfig;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.SeasonMoment;
import dev.example.seasoncycle.service.SeasonState;
import dev.example.worldcore.api.ApiVersion;
import dev.example.worldcore.api.Box;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.Namespace;
import dev.example.worldcore.api.PropertyKey;
import dev.example.worldcore.api.Region;
import dev.example.worldcore.api.SettlementType;
import dev.example.worldcore.api.Stamped;
import dev.example.worldcore.api.WorldCore;
import dev.example.worldcore.testing.FakeWorldCore;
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
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorldLinkTest {

    private static final PropertyKey<String> SEASON =
            new PropertyKey<>(new Key("seasoncycle", "season"), String.class);
    private static final TemperatureSource NO_TEMPERATURES = (w, x, y, z) -> OptionalDouble.empty();

    private final Plugin plugin = mock(Plugin.class);
    private final Server server = mock(Server.class);
    private final ServicesManager services = mock(ServicesManager.class);
    private final World world = mock(World.class);
    private final UUID worldId = UUID.randomUUID();
    private long clock = 1_000L;
    private FakeWorldCore core;

    @BeforeEach
    void setUp() {
        core = new FakeWorldCore(() -> clock);
        when(plugin.getName()).thenReturn("SeasonCycle");
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        when(server.getServicesManager()).thenReturn(services);
        when(services.load(WorldCore.class)).thenReturn(core);
        when(world.getUID()).thenReturn(worldId);
    }

    private WorldLink connect() {
        return WorldLink.connect(plugin, NO_TEMPERATURES);
    }

    private Optional<Stamped<String>> stored(UUID target) {
        return core.property(target, SEASON);
    }

    @Test
    void theSeasonIsASectionOfTheSharedSidebar() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        Key section = new Key("seasoncycle", "season");
        WorldLink link = connect();
        link.showSeason(player, new SeasonMoment(Season.SPRING, 0, 20));
        assertEquals(List.of(Component.text("Season: SPRING"), Component.text("Day 1 of 20")),
                core.sidebar().section(section, player.getUniqueId()).orElseThrow().lines());
        link.hideSeason(player);
        assertTrue(core.sidebar().section(section, player.getUniqueId()).isEmpty());
    }

    @Test
    void untouchedPlacesAreFoundByOverlayBoxAndBaseRegion() {
        Key tag = new Key("seasoncycle", "untouched");
        Region base = new Region(UUID.randomUUID(), worldId, false, "Fields", new Key("worldcore", "plains"),
                "worldcore", new Box(0, 0, 0, 99, 255, 99), 0, 0L);
        Region arena = new Region(UUID.randomUUID(), worldId, true, "Arena", new Key("worldcore", "area"),
                "worldcore", new Box(0, 60, 0, 9, 70, 9), 0, 0L);
        Region elsewhere = new Region(UUID.randomUUID(), UUID.randomUUID(), true, "Other", new Key("worldcore", "area"),
                "worldcore", new Box(20, 60, 20, 29, 70, 29), 0, 0L);
        for (Region region : List.of(base, arena, elsewhere)) {
            core.putRegion(region);
        }
        WorldLink link = connect();
        assertFalse(link.untouchedIn(world).covers(5, 64, 5));

        core.setTag(arena.id(), tag, true);
        core.setTag(elsewhere.id(), tag, true);
        assertTrue(link.untouchedIn(world).covers(5, 64, 5));
        assertFalse(link.untouchedIn(world).covers(5, 80, 5), "above it");
        assertFalse(link.untouchedIn(world).covers(25, 64, 25), "another world");

        core.setTag(base.id(), tag, true);
        assertTrue(link.untouchedIn(world).covers(50, 80, 50));
        assertFalse(link.untouchedIn(world).covers(200, 64, 200), "no region");
    }

    @Test
    void claimsHaveSeasonsUnlessTagged() {
        Region claim = new Region(UUID.randomUUID(), worldId, true, "Steve's Claim", WorldCore.SETTLEMENT,
                Region.OWNER_ADMIN, new Box(0, 60, 0, 9, 319, 9), 0, 0L);
        core.putRegion(claim);
        WorldLink link = connect();
        core.putSettlementType(claim.id(), SettlementType.PLAYER_CLAIM);
        assertFalse(link.untouchedIn(world).covers(5, 64, 5));

        core.setTag(claim.id(), new Key("seasoncycle", "untouched"), true);
        assertTrue(link.untouchedIn(world).covers(5, 64, 5));
    }

    @Test
    void aTaggedRegionIsAGreenhouse() {
        Key tag = new Key("seasoncycle", "greenhouse");
        UUID base = UUID.randomUUID();
        UUID overlay = UUID.randomUUID();
        core.putRegion(new Region(base, worldId, false, "Fields", new Key("worldcore", "plains"), "worldcore",
                new Box(0, 0, 0, 99, 255, 99), 0, 0L));
        core.putRegion(new Region(overlay, worldId, true, "Glasshouse", new Key("worldcore", "area"), "worldcore",
                new Box(0, 60, 0, 9, 70, 9), 0, 0L));
        WorldLink link = connect();
        assertFalse(link.isGreenhouse(world, 5, 64, 5));
        core.setTag(overlay, tag, true);
        assertTrue(link.isGreenhouse(world, 5, 64, 5));
        assertFalse(link.isGreenhouse(world, 5, 80, 5), "above it");
        core.setTag(base, tag, true);
        assertTrue(link.isGreenhouse(world, 50, 80, 50));
        assertFalse(link.isGreenhouse(world, 200, 64, 200), "no region");
    }

    @Test
    void publishingSetsChangesAndClearsTheSeasonProperty() {
        WorldLink link = connect();

        link.publishSeason(world, Optional.of(Season.SPRING));
        assertEquals("spring", stored(worldId).orElseThrow().value());

        clock = 2_000L;
        link.publishSeason(world, Optional.of(Season.AUTUMN));
        assertEquals("autumn", stored(worldId).orElseThrow().value());
        assertEquals(2_000L, stored(worldId).orElseThrow().writtenAt());

        link.publishSeason(world, Optional.empty());
        assertTrue(stored(worldId).isEmpty());
    }

    @Test
    void publishingTheSameSeasonTwiceKeepsWrittenAt() {
        WorldLink link = connect();
        link.publishSeason(world, Optional.of(Season.WINTER));
        long firstWrite = stored(worldId).orElseThrow().writtenAt();

        clock = 9_000L;
        link.publishSeason(world, Optional.of(Season.WINTER));
        assertEquals(firstWrite, stored(worldId).orElseThrow().writtenAt());
    }

    @Test
    void refusesWhenWorldCoreIsNotRunning() {
        when(services.load(WorldCore.class)).thenReturn(null);

        IllegalStateException e = assertThrows(IllegalStateException.class, this::connect);

        assertTrue(e.getMessage().contains("not running"));
    }

    @Test
    void refusesAnIncompatibleWorldCore() {
        WorldCore old = mock(WorldCore.class);
        when(old.apiVersion()).thenReturn("0.9.0");
        when(services.load(WorldCore.class)).thenReturn(old);

        IllegalStateException e = assertThrows(IllegalStateException.class, this::connect);

        assertTrue(e.getMessage().contains("0.9.0"));
        verify(old, never()).claim(plugin);
    }

    @Test
    void aClaimRefusedByWorldCoreThrowsWithTheCause() {
        WorldCore refusing = mock(WorldCore.class);
        IllegalStateException cause = new IllegalStateException("held by another plugin");
        when(refusing.apiVersion()).thenReturn(ApiVersion.CURRENT);
        when(refusing.claim(plugin)).thenThrow(cause);
        when(services.load(WorldCore.class)).thenReturn(refusing);

        IllegalStateException e = assertThrows(IllegalStateException.class, this::connect);

        assertSame(cause, e);
    }

    @Test
    void aQueryRefusedByWorldCoreThrowsWithTheCause() {
        WorldCore refusing = mock(WorldCore.class);
        Namespace namespace = mock(Namespace.class);
        IllegalStateException cause = new IllegalStateException("query name taken");
        when(refusing.apiVersion()).thenReturn(ApiVersion.CURRENT);
        when(refusing.claim(plugin)).thenReturn(namespace);
        doThrow(cause).when(namespace).registerQuery(eq(WorldCore.TEMPERATURE), any());
        when(services.load(WorldCore.class)).thenReturn(refusing);

        IllegalStateException e = assertThrows(IllegalStateException.class, this::connect);

        assertSame(cause, e.getCause());
    }

    @Test
    void anUntrackedNetherGetsNoProperty() throws Exception {
        SeasonState state = new SeasonState(TestConfig.load(
                YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"))).settings());
        World nether = mock(World.class);
        UUID netherId = UUID.randomUUID();
        when(nether.getUID()).thenReturn(netherId);
        when(nether.getName()).thenReturn("world_nether");
        when(nether.getEnvironment()).thenReturn(World.Environment.NETHER);
        state.registerIfNeeded(nether);
        when(world.getName()).thenReturn("world");
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        state.registerIfNeeded(world);

        WorldLink link = connect();
        link.publishSeason(nether, state.seasonIn(nether));
        link.publishSeason(world, state.seasonIn(world));

        assertTrue(stored(netherId).isEmpty());
        assertEquals("spring", stored(worldId).orElseThrow().value());
    }
}
