package dev.example.seasoncycle.command;

import dev.example.seasoncycle.SeasonCyclePlugin;
import dev.example.seasoncycle.TestConfig;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.service.SeasonState;
import dev.example.seasoncycle.worldcore.WorldLink;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.File;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SeasonCycleCommandTest {

    private final World world = mock(World.class);
    private final Player player = mock(Player.class);
    private final Server server = mock(Server.class);
    private SeasonState state;
    private final WorldLink links = mock(WorldLink.class);
    private SeasonCycleCommand command;

    @BeforeEach
    void setUp() throws Exception {
        state = new SeasonState(TestConfig.load(
                YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"))).settings());
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(world.getName()).thenReturn("world");
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        when(world.getMaxHeight()).thenReturn(320);
        when(world.getTemperature(anyInt(), anyInt(), anyInt())).thenReturn(0.8);
        Block air = mock(Block.class);
        when(air.getWorld()).thenReturn(world);
        when(air.getType()).thenReturn(Material.AIR);
        when(air.isPassable()).thenReturn(true);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(air);
        Location at = mock(Location.class);
        when(at.getBlock()).thenReturn(air);
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(at);
        when(player.hasPermission("seasoncycle.status")).thenReturn(true);
        when(server.getWorld("world")).thenReturn(world);
        when(server.getWorlds()).thenReturn(List.of(world));
        SeasonCyclePlugin plugin = mock(SeasonCyclePlugin.class);
        when(plugin.getServer()).thenReturn(server);
        state.registerIfNeeded(world);
        command = new SeasonCycleCommand(plugin, state, links);
    }

    private String run(String... args) {
        command.onCommand(player, null, "seasoncycle", args);
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(player, atLeastOnce()).sendMessage(sent.capture());
        return String.join("\n", sent.getAllValues().stream()
                .map(PlainTextComponentSerializer.plainText()::serialize).toList());
    }

    private List<String> complete(String... args) {
        return command.onTabComplete(player, null, "seasoncycle", args);
    }

    @Test
    void statusSaysWhenTheNextSeasonStarts() {
        state.calendars().setSeason(world.getUID(), Season.SPRING, 4);
        String status = run("status");
        assertTrue(status.contains("day 5 of 6") && status.contains("SUMMER in 2 day(s)"), status);
    }

    @Test
    void theConsoleSeesEveryTrackedWorld() {
        World nether = mock(World.class);
        when(nether.getName()).thenReturn("world_nether");
        when(nether.getEnvironment()).thenReturn(World.Environment.NETHER);
        when(server.getWorlds()).thenReturn(List.of(world, nether));
        CommandSender console = mock(CommandSender.class);
        when(console.hasPermission("seasoncycle.status")).thenReturn(true);
        command.onCommand(console, null, "seasoncycle", new String[] {"status"});
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(console).sendMessage(sent.capture());
        assertTrue(PlainTextComponentSerializer.plainText().serialize(sent.getValue()).startsWith("world: SPRING"));
    }

    @Test
    void setSeasonSaysWhyNothingChanged() {
        when(player.hasPermission("seasoncycle.admin")).thenReturn(true);
        assertTrue(run("setseason", "world", "spring").contains("already on that day"));
        when(world.getEnvironment()).thenReturn(World.Environment.NETHER);
        assertTrue(run("setseason", "world", "winter").contains("is not tracked"));
    }

    @Test
    void climateNeverAnswersForAnotherPlaceThanAsked() {
        assertTrue(run("climate", "world_flat").contains("Usage"));
        assertTrue(run("climate", "world", "10").contains("Usage"));
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        assertTrue(run("climate", "world", "10", "20").contains("world climate at (10, 20)"));
        assertTrue(run("climate").contains("world climate at (0, 0)"));
    }

    @Test
    void cropsExplainsAPlainsWinter() {
        state.calendars().setSeason(world.getUID(), Season.WINTER, 5);
        String report = run("crops");
        assertTrue(report.contains("Too cold: ") && report.contains("wheat"), report);
        assertTrue(report.contains("potatoes 67%"), report);
    }

    @Test
    void cropsSaysWhenAGreenhouseHelps() {
        state.calendars().setSeason(world.getUID(), Season.WINTER, 5);
        Block glass = mock(Block.class);
        when(glass.getType()).thenReturn(Material.GLASS);
        when(world.getBlockAt(0, 3, 0)).thenReturn(glass);
        String report = run("crops");
        assertTrue(report.contains("greenhouse") && report.contains("wheat 100%"), report);
        assertTrue(!report.contains("Too cold"), report);
    }

    @Test
    void completionFiltersAndHidesAdminCommands() {
        assertEquals(List.of("status", "climate", "crops"), complete(""));
        assertEquals(List.of("climate", "crops"), complete("c"));
        assertEquals(List.of("world"), complete("status", "w"));
        assertEquals(List.of(), complete("setseason", ""));
        assertEquals(List.of(), complete("setseason", "world", "s"));
        when(player.hasPermission("seasoncycle.admin")).thenReturn(true);
        assertEquals(List.of("setseason"), complete("se"));
        assertEquals(List.of("spring", "summer"), complete("setseason", "world", "s"));
    }
}
