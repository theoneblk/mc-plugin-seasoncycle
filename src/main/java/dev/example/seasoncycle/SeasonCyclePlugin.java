package dev.example.seasoncycle;

import dev.example.seasoncycle.command.SeasonCycleCommand;
import dev.example.seasoncycle.config.ConfigLoader;
import dev.example.seasoncycle.config.PluginSettings;
import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.AnnounceSettings;
import dev.example.seasoncycle.domain.BlockEffectSettings;
import dev.example.seasoncycle.domain.Climate;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.SeasonChange;
import dev.example.seasoncycle.domain.SeasonMoment;
import dev.example.seasoncycle.domain.WeatherEventType;
import dev.example.seasoncycle.domain.WorldCalendar;
import dev.example.seasoncycle.event.SeasonTransitionEvent;
import dev.example.seasoncycle.listener.BlockOwnershipListener;
import dev.example.seasoncycle.listener.FarmingListener;
import dev.example.seasoncycle.listener.WeatherCycleListener;
import dev.example.seasoncycle.listener.WildlifeBreedingListener;
import dev.example.seasoncycle.listener.WinterFishingListener;
import dev.example.seasoncycle.service.BlockEffectEngine;
import dev.example.seasoncycle.service.CalendarService;
import dev.example.seasoncycle.service.SeasonTemperatures;
import dev.example.seasoncycle.service.SeasonState;
import dev.example.seasoncycle.service.SeasonalWeather;
import dev.example.seasoncycle.service.SnowfallView;
import dev.example.seasoncycle.storage.StateStore;
import dev.example.seasoncycle.worldcore.WorldLink;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigFile;
import dev.example.worldcore.api.Notice;
import dev.example.worldcore.api.StorageException;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;

public final class SeasonCyclePlugin extends JavaPlugin implements Listener {

    private static final Sound CHIME =
            Sound.sound(Key.key("block.note_block.chime"), Sound.Source.MASTER, 1.0f, 1.0f);
    /** How often state is written to disk while running, bounding what a crash can lose. */
    private static final long AUTOSAVE_INTERVAL_TICKS = 20L * 60 * 5;
    private static final int CLOCK_INTERVAL_TICKS = 20;
    /** Below this, vanilla already shows snow instead of rain. */
    private static final double VANILLA_SNOW_TEMPERATURE = 0.15;

    private SeasonState state;
    private BlockEffectEngine blockEffectEngine;
    private StateStore store;
    private final SeasonalWeather seasonalWeather = new SeasonalWeather();
    private final SnowfallView snowfallView = new SnowfallView();
    private BukkitTask blockEffectTask;
    /** World clock reading at the last check, to notice time skipped by sleeping. */
    private final Map<UUID, Long> lastWorldTime = new HashMap<>();
    private WorldLink worldLink;
    private SeasonTemperatures temperatures;

    @Override
    public void onEnable() {
        try {
            worldLink = WorldLink.connect(this, (world, x, y, z) -> temperatures == null
                    ? OptionalDouble.empty()
                    : temperatures.at(world, x, y, z));
        } catch (IllegalStateException e) {
            getLogger().severe(e.getMessage() + " Disabling " + getName() + ".");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        PluginSettings settings;
        try {
            ConfigFile.Loaded<PluginSettings> loaded = loadSettings();
            settings = loaded.settings();
            loaded.warnings().forEach(warning -> getLogger().warning("config.yml: " + warning));
        } catch (ConfigException e) {
            e.errors().forEach(error -> getLogger().severe("config.yml: " + error));
            getLogger().severe("Fix config.yml and restart. SeasonCycle is disabled.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        state = new SeasonState(settings);
        blockEffectEngine = new BlockEffectEngine(settings.blockEffects());
        try {
            store = StateStore.open(getDataFolder().toPath().resolve("data"), state, getLogger());
        } catch (StorageException e) {
            getLogger().severe("Could not start storage: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        syncWorlds();

        temperatures = new SeasonTemperatures(id -> getServer().getWorld(id), state);
        publishSeasons();

        DoubleSupplier random = () -> ThreadLocalRandom.current().nextDouble();
        for (Listener listener : List.of(this,
                new FarmingListener(state, random, worldLink),
                new WildlifeBreedingListener(state, random, worldLink),
                new WinterFishingListener(state, random),
                new BlockOwnershipListener(blockEffectEngine),
                new WeatherCycleListener(this))) {
            getServer().getPluginManager().registerEvents(listener, this);
        }

        PluginCommand command = getCommand("seasoncycle");
        if (command != null) {
            SeasonCycleCommand handler = new SeasonCycleCommand(this, state, worldLink);
            command.setExecutor(handler);
            command.setTabCompleter(handler);
        }

        getServer().getScheduler().runTaskTimer(this, this::clockTick,
                CLOCK_INTERVAL_TICKS, CLOCK_INTERVAL_TICKS);
        getServer().getScheduler().runTaskTimer(this, this::snowfallTick,
                SnowfallView.PERIOD_TICKS, SnowfallView.PERIOD_TICKS);
        Executor background = task -> getServer().getScheduler().runTaskAsynchronously(this, task);
        getServer().getScheduler().runTaskTimer(this, () -> store.autosave(background),
                AUTOSAVE_INTERVAL_TICKS, AUTOSAVE_INTERVAL_TICKS);
        worldLink.includeInBackup(this, file -> store.backUpTo(file, background));
        scheduleBlockEffects(settings.blockEffects().intervalTicks());
        refreshAllHuds();

        getLogger().info("SeasonCycle enabled. Tracking "
                + getServer().getWorlds().stream().filter(state::tracks).count() + " world(s).");
    }

    @Override
    public void onDisable() {
        snowfallView.stopAll(getServer());
        if (store != null) {
            getServer().getWorlds().forEach(blockEffectEngine::suspend);
            store.saveAndClose();
            store = null;
        }
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        state.registerIfNeeded(event.getWorld());
        refreshWeather(event.getWorld());
        worldLink.publishSeason(event.getWorld(), state.seasonIn(event.getWorld()));
    }

    /** Forgets the clock reading so a world that loads again is measured from its fresh clock. */
    @EventHandler
    public void onWorldUnload(WorldUnloadEvent event) {
        lastWorldTime.remove(event.getWorld().getUID());
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        refreshHud(event.getPlayer());
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        refreshHud(event.getPlayer());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        snowfallView.stop(event.getPlayer());
    }

    private void refreshAllHuds() {
        getServer().getOnlinePlayers().forEach(this::refreshHud);
    }

    private void refreshHud(Player player) {
        Optional<WorldCalendar> calendar =
                state.settings().sidebar() ? state.calendarFor(player.getWorld()) : Optional.empty();
        if (calendar.isPresent()) {
            worldLink.showSeason(player, state.moment(calendar.get()));
        } else {
            worldLink.hideSeason(player);
        }
    }

    private void scheduleBlockEffects(int period) {
        if (blockEffectTask != null) {
            blockEffectTask.cancel();
        }
        blockEffectTask = getServer().getScheduler().runTaskTimer(this, this::blockEffectTick, period, period);
    }

    private void clockTick() {
        for (World world : getServer().getWorlds()) {
            if (state.calendarFor(world).isEmpty()) {
                // Or time spent on ignored-worlds would count once the world is tracked again.
                lastWorldTime.remove(world.getUID());
                continue;
            }
            long now = world.getFullTime();
            Long previous = lastWorldTime.put(world.getUID(), now);
            int days = state.calendars().addTicks(world.getUID(), CalendarService.elapsedTicks(
                    previous == null ? now : previous, now, CLOCK_INTERVAL_TICKS));
            for (int i = 0; i < days; i++) {
                advanceDay(world);
            }
            if (days > 0) {
                refreshWeather(world);
                world.getPlayers().forEach(this::refreshHud);
            }
        }
    }

    private void advanceDay(World world) {
        state.calendars().advanceDayChange(world.getUID())
                .ifPresent(change -> applyTransition(world, change.from(), change.to()));
        Optional<WeatherEventType> before = state.activeWeatherEvent(world).map(ActiveWeatherEvent::type);
        Optional<WeatherEventType> after = state.weatherEvents()
                .tickDaily(world.getUID(), state.calendarFor(world).orElseThrow().currentSeason())
                .map(ActiveWeatherEvent::type);
        announceWeatherEvent(world, before, after);
    }

    private void announceWeatherEvent(World world, Optional<WeatherEventType> before,
            Optional<WeatherEventType> after) {
        if (!before.equals(after)) {
            before.ifPresent(type -> announce(world, name(type) + " over", switch (type) {
                case DROUGHT -> "The drought has broken.";
                case HARSH_WINTER -> "The bitter cold is easing.";
            }));
            after.ifPresent(type -> announce(world, name(type), switch (type) {
                case DROUGHT -> "A drought has begun. Open fields will dry out.";
                case HARSH_WINTER -> "A harsh winter sets in. Expect deep cold and long storms.";
            }));
        }
    }

    private static String name(WeatherEventType type) {
        return type == WeatherEventType.DROUGHT ? "Drought" : "Harsh winter";
    }

    private void applyTransition(World world, Season previous, Season newSeason) {
        // Before the event, so listeners reading the season see the new one.
        worldLink.publishSeason(world, Optional.of(newSeason));
        worldLink.seasonChanged(world, previous, newSeason);
        getServer().getPluginManager().callEvent(new SeasonTransitionEvent(world, newSeason));
        announce(world, newSeason.toString(), "The season has changed to " + newSeason + ".");
    }

    /** Admin override: jumps a world to a 0-based day of a season. @return whether anything changed */
    public boolean setSeason(World world, Season season, int day) {
        Optional<WorldCalendar> calendar = state.calendarFor(world);
        if (calendar.isEmpty()) {
            return false;
        }
        Optional<SeasonChange> change = state.calendars().forceSeason(world.getUID(), season, day);
        if (change.isEmpty()) {
            return false;
        }
        if (change.get().changed()) {
            Optional<WeatherEventType> event = state.activeWeatherEvent(world).map(ActiveWeatherEvent::type);
            state.weatherEvents().endIfOutOfSeason(world.getUID(), season);
            applyTransition(world, change.get().from(), season);
            announceWeatherEvent(world, event, state.activeWeatherEvent(world).map(ActiveWeatherEvent::type));
        }
        refreshWeather(world);
        world.getPlayers().forEach(this::refreshHud);
        return true;
    }

    public SeasonalWeather seasonalWeather() {
        return seasonalWeather;
    }

    /** Whether SeasonCycle currently times this world's storms and dry spells. */
    public boolean controlsWeather(World world) {
        return state.settings().weather().enabled()
                && state.calendarFor(world).isPresent()
                && seasonalWeather.hasWeatherCycle(world);
    }

    /**
     * World-wide precipitation modifier: the season's, combined with any active weather
     * event. 1.0 (vanilla) wherever SeasonCycle does not control the weather.
     */
    public double precipitationModifier(World world) {
        if (!controlsWeather(world)) {
            return 1.0;
        }
        Season season = state.seasonIn(world).orElseThrow();
        Climate seasonal = new Climate(0.0,
                state.settings().climate().modifierFor(season).precipitationModifier());
        return state.weatherEvents().apply(world.getUID(), seasonal).precipitationModifier();
    }

    /** Re-times a world's current storm or dry spell after anything that may change its modifier. */
    private void refreshWeather(World world) {
        seasonalWeather.refresh(world, precipitationModifier(world));
        if (!controlsWeather(world)) {
            seasonalWeather.release(world);
        }
    }

    private void syncWorlds() {
        getServer().getWorlds().forEach(state::registerIfNeeded);
        getServer().getWorlds().forEach(this::refreshWeather);
    }

    /** Publishes every loaded world's season, clearing the untracked and ignored ones. */
    private void publishSeasons() {
        for (World world : getServer().getWorlds()) {
            worldLink.publishSeason(world, state.seasonIn(world));
        }
    }

    private void announce(World world, String title, String message) {
        AnnounceSettings announce = state.settings().calendar().announceFor(world.getName());
        Notice notice = Notice.news(world.getPlayers());
        if (announce.chat()) {
            notice = notice.chat(Component.text(message, NamedTextColor.AQUA));
        }
        if (announce.title()) {
            notice = notice.title(Title.title(Component.text(title, NamedTextColor.AQUA), Component.text(message)));
        }
        if (announce.sound()) {
            notice = notice.sound(CHIME);
        }
        worldLink.publish(notice);
    }

    private void blockEffectTick() {
        for (World world : getServer().getWorlds()) {
            state.calendarFor(world).ifPresent(calendar -> {
                // Resolved once per pass; only the biome differs between columns.
                SeasonMoment moment = state.moment(calendar);
                blockEffectEngine.tick(world, new BlockEffectEngine.Conditions(
                        calendar.currentSeason(), world.hasStorm(), state.isDrought(world),
                        state.seasonClock(calendar),
                        (x, y, z) -> state.climate(world, moment, x, y, z).temperature(),
                        (x, y, z) -> worldLink.isGreenhouse(world, x, y, z),
                        state.settings().farming()));
            });
        }
    }

    private void snowfallTick() {
        BlockEffectSettings effects = state.settings().blockEffects();
        boolean shown = effects.enabled() && effects.snow().enabled() && effects.snow().showSnowfall();
        for (Player player : getServer().getOnlinePlayers()) {
            Location at = player.getLocation();
            World world = player.getWorld();
            int x = at.getBlockX();
            int y = at.getBlockY();
            int z = at.getBlockZ();
            snowfallView.update(player, shown && world.hasStorm() && state.seasonIn(world).isPresent()
                    && world.getTemperature(x, y, z) >= VANILLA_SNOW_TEMPERATURE
                    && state.temperatureAt(world, x, y, z) <= effects.snow().threshold());
        }
    }

    private ConfigFile.Loaded<PluginSettings> loadSettings() throws ConfigException {
        return ConfigFile.load(this, ConfigLoader::example,
                (config, warnings) -> ConfigLoader.load(config, Material::isItem, warnings));
    }

    /**
     * Reads config.yml again and applies it.
     *
     * @return what the admin should know
     * @throws ConfigException if the file can't be used; the previous settings then stay in use
     */
    public List<String> reloadSettings() throws ConfigException {
        ConfigFile.Loaded<PluginSettings> loaded = loadSettings();
        PluginSettings fresh = loaded.settings();
        int previousInterval = state.settings().blockEffects().intervalTicks();
        state.updateSettings(fresh);
        blockEffectEngine.updateSettings(fresh.blockEffects());
        if (fresh.blockEffects().intervalTicks() != previousInterval) {
            scheduleBlockEffects(fresh.blockEffects().intervalTicks());
        }
        syncWorlds();
        publishSeasons();
        refreshAllHuds();
        return loaded.warnings();
    }

}
