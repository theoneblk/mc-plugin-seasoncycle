package dev.example.seasoncycle.command;

import dev.example.seasoncycle.SeasonCyclePlugin;
import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.Climate;
import dev.example.seasoncycle.domain.FarmingSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.SeasonMoment;
import dev.example.seasoncycle.domain.WorldCalendar;
import dev.example.seasoncycle.service.Greenhouses;
import dev.example.seasoncycle.service.SeasonState;
import dev.example.seasoncycle.worldcore.WorldLink;
import dev.example.worldcore.api.Commands;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class SeasonCycleCommand implements CommandExecutor, TabCompleter {

    private final SeasonCyclePlugin plugin;
    private final SeasonState state;
    private final WorldLink links;

    public SeasonCycleCommand(SeasonCyclePlugin plugin, SeasonState state, WorldLink links) {
        this.links = links;
        this.plugin = plugin;
        this.state = state;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "status" -> status(sender, args);
            case "climate" -> climate(sender, args);
            case "crops" -> crops(sender);
            case "setseason" -> setSeason(sender, args);
            case "reload" -> reload(sender);
            default -> Commands.error(sender, "Usage: /seasoncycle [status|climate|crops|setseason|reload]");
        }
        return true;
    }

    private void status(CommandSender sender, String[] args) {
        if (!Commands.allowed(sender, "seasoncycle.status")) {
            return;
        }
        String worldName = args.length > 1 ? args[1] : worldOf(sender);
        if (worldName == null) {
            statusOfEveryWorld(sender);
            return;
        }
        Optional<World> world = world(worldName);
        Optional<WorldCalendar> calendar = world.flatMap(state::calendarFor);
        if (calendar.isEmpty()) {
            notTracked(sender, worldName);
            return;
        }
        sendStatus(sender, world.get(), calendar.get());
    }

    /** For the console, which is in no world. */
    private void statusOfEveryWorld(CommandSender sender) {
        List<World> tracked = plugin.getServer().getWorlds().stream()
                .filter(world -> state.calendarFor(world).isPresent()).toList();
        if (tracked.isEmpty()) {
            Commands.error(sender, "No loaded world is tracked by SeasonCycle.");
        }
        tracked.forEach(world -> sendStatus(sender, world, state.calendarFor(world).orElseThrow()));
    }

    private void sendStatus(CommandSender sender, World world, WorldCalendar c) {
        SeasonMoment moment = state.moment(c);
        String weatherSuffix = state.activeWeatherEvent(world).map(e -> " [" + e.type() + ", " + e.daysRemaining()
                + " day(s) left]").orElse("");
        Commands.success(sender, c.worldName() + ": " + c.currentSeason()
                + " (day " + (moment.day() + 1) + " of " + moment.length() + ", " + c.totalDaysElapsed()
                + " total days), " + c.currentSeason().next() + " in " + (moment.length() - moment.day())
                + " day(s)" + weatherSuffix);
    }

    /** Tells a player how each configured crop would do where they stand. */
    private void crops(CommandSender sender) {
        if (!Commands.allowed(sender, "seasoncycle.status")) {
            return;
        }
        Player player = Commands.player(sender);
        if (player == null) {
            return;
        }
        World world = player.getWorld();
        Optional<Season> season = state.seasonIn(world);
        if (season.isEmpty()) {
            notTracked(sender, world.getName());
            return;
        }
        // Farmland is not a full block, so a player standing on it is inside it; crops are above.
        Block at = player.getLocation().getBlock();
        Block here = at.getType() == Material.FARMLAND ? at.getRelative(0, 1, 0) : at;
        FarmingSettings farming = state.settings().farming();
        double temperature = state.temperatureAt(world, here.getX(), here.getY(), here.getZ());
        boolean sheltered = Greenhouses.shelters(here, farming, links);

        List<String> growing = new ArrayList<>();
        List<String> dormant = new ArrayList<>();
        List<String> frozen = new ArrayList<>();
        for (Material crop : farming.cropMultipliers().keySet().stream().sorted().toList()) {
            String name = crop.name().toLowerCase(Locale.ROOT).replace("_stem", "").replace('_', ' ');
            double rate = farming.growthRate(crop, season.get(), temperature);
            if (sheltered) {
                rate = Math.max(1, rate);
            }
            if (rate > 0) {
                growing.add(name + " " + Math.round(rate * 100) + "%");
            } else if (farming.isFrozen(crop, temperature)) {
                frozen.add(name);
            } else {
                dormant.add(name);
            }
        }
        Commands.success(sender, String.format(Locale.ROOT, "Crops here: %s, temperature %.2f%s",
                season.get(), temperature, sheltered ? ", greenhouse" : ""));
        sendCrops(sender, "Growing: ", growing, NamedTextColor.GREEN);
        sendCrops(sender, "Not growing: ", dormant, NamedTextColor.YELLOW);
        sendCrops(sender, "Too cold: ", frozen, NamedTextColor.AQUA);
    }

    private static void sendCrops(CommandSender sender, String label, List<String> crops, NamedTextColor color) {
        if (!crops.isEmpty()) {
            Commands.reply(sender, label + String.join(", ", crops), color);
        }
    }

    private void climate(CommandSender sender, String[] args) {
        if (!Commands.allowed(sender, "seasoncycle.status")) {
            return;
        }
        String worldName;
        final int x;
        final int z;
        if (args.length >= 4) {
            worldName = args[1];
            Integer parsedX = parse(args[2]);
            Integer parsedZ = parse(args[3]);
            if (parsedX == null || parsedZ == null) {
                Commands.error(sender, "x and z must be integers.");
                return;
            }
            x = parsedX;
            z = parsedZ;
        } else if (args.length == 1 && sender instanceof Player player) {
            worldName = player.getWorld().getName();
            x = player.getLocation().getBlockX();
            z = player.getLocation().getBlockZ();
        } else {
            Commands.error(sender, "Usage: /seasoncycle climate [<world> <x> <z>]");
            return;
        }
        Optional<World> world = world(worldName);
        if (world.isPresent() && !world.get().isChunkLoaded(x >> 4, z >> 4)) {
            Commands.error(sender, "That area is not loaded; go there or pick a closer spot.");
            return;
        }
        Optional<Climate> climate = world.flatMap(w -> state.surfaceClimate(w, x, z));
        if (climate.isEmpty()) {
            notTracked(sender, worldName);
            return;
        }
        Climate c = climate.get();
        Optional<ActiveWeatherEvent> weatherEvent = world.flatMap(state::activeWeatherEvent);
        String weatherSuffix = weatherEvent.map(e -> " [" + e.type() + "]").orElse("");
        Commands.success(sender, String.format(Locale.ROOT,
                "%s climate at (%d, %d): temperature %.2f, precipitation x%.2f%s",
                worldName, x, z, c.temperature(), c.precipitationModifier(), weatherSuffix));
    }

    private void setSeason(CommandSender sender, String[] args) {
        if (!Commands.allowed(sender, "seasoncycle.admin")) {
            return;
        }
        if (args.length < 3) {
            Commands.error(sender, "Usage: /seasoncycle setseason <world> <season> [day]");
            return;
        }
        String worldName = args[1];
        World world = plugin.getServer().getWorld(worldName);
        if (world == null) {
            Commands.error(sender, "No such world: " + worldName);
            return;
        }
        Season season;
        try {
            season = Season.valueOf(args[2].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            Commands.error(sender, "Unknown season: " + args[2] + " (spring, summer, autumn, winter)");
            return;
        }
        Integer day = args.length > 3 ? parse(args[3]) : Integer.valueOf(1);
        if (day == null || day < 1) {
            Commands.error(sender, "Day must be a whole number, 1 or higher.");
            return;
        }
        if (state.calendarFor(world).isEmpty()) {
            notTracked(sender, worldName);
            return;
        }
        if (!plugin.setSeason(world, season, day - 1)) {
            Commands.error(sender, worldName + " is already on that day.");
            return;
        }
        // The day asked for may be past the season's end, so report the one it became.
        SeasonMoment now = state.calendarFor(world).map(state::moment).orElseThrow();
        Commands.success(sender, worldName + " is now in " + season + ", day " + (now.day() + 1)
                + " of " + now.length() + ".");
    }

    private static void notTracked(CommandSender sender, String worldName) {
        Commands.error(sender, worldName + " is not tracked by SeasonCycle.");
    }

    private Optional<World> world(String name) {
        return Optional.ofNullable(plugin.getServer().getWorld(name));
    }

    private static Integer parse(String number) {
        try {
            return Integer.valueOf(number);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String worldOf(CommandSender sender) {
        if (sender instanceof Player player) {
            return player.getWorld().getName();
        }
        return null;
    }

    private void reload(CommandSender sender) {
        if (Commands.allowed(sender, "seasoncycle.admin")) {
            Commands.reload(sender, plugin::reloadSettings);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias,
            String[] args) {
        boolean admin = sender.hasPermission("seasoncycle.admin");
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            if (sender.hasPermission("seasoncycle.status")) {
                options.addAll(List.of("status", "climate", "crops"));
            }
            if (admin) {
                options.addAll(List.of("setseason", "reload"));
            }
        } else if (args.length == 2) {
            boolean takesWorld = switch (args[0].toLowerCase(Locale.ROOT)) {
                case "status", "climate" -> sender.hasPermission("seasoncycle.status");
                case "setseason" -> admin;
                default -> false;
            };
            if (takesWorld) {
                plugin.getServer().getWorlds().stream().filter(state::tracks).map(World::getName)
                        .forEach(options::add);
            }
        } else if (args.length == 3 && admin && "setseason".equalsIgnoreCase(args[0])) {
            options.addAll(List.of("spring", "summer", "autumn", "winter"));
        }
        return Commands.complete(options, args[args.length - 1]);
    }
}
