package dev.example.seasoncycle.config;

import dev.example.seasoncycle.domain.AnnounceSettings;
import dev.example.seasoncycle.domain.BlockEffectSettings;
import dev.example.seasoncycle.domain.CalendarSettings;
import dev.example.seasoncycle.domain.ClimateSettings;
import dev.example.seasoncycle.domain.FarmingSettings;
import dev.example.seasoncycle.domain.RewardSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.SeasonClimateModifier;
import dev.example.seasoncycle.domain.SeasonLengths;
import dev.example.seasoncycle.domain.TemperatureRange;
import dev.example.seasoncycle.domain.WeatherEventSettings;
import dev.example.seasoncycle.domain.WeatherSettings;
import dev.example.seasoncycle.domain.WildlifeSettings;
import dev.example.worldcore.api.ConfigException;
import org.bukkit.Material;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads and validates config.yml. Every problem is reported with the key that caused it. */
public final class ConfigLoader {

    /** Highest growth or breeding rate; 3 means three times vanilla. */
    private static final double MAX_RATE = 3.0;
    private static final TemperatureRange ANY_TEMPERATURE = new TemperatureRange(
            -Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE);
    private static final List<String> DEFAULT_TREASURE =
            List.of("blue_ice", "prismarine_crystals", "nautilus_shell");

    /** Entries that admins name themselves: worlds, crops and animals. */
    private static final Pattern OWN_ENTRY = Pattern.compile(
            "(calendar\\.worlds|announce\\.worlds|farming\\.crops|wildlife\\.breeding)\\.[^.]+(?:\\.(.+))?");

    private final ConfigurationSection root;
    private final Predicate<Material> isItem;
    private final List<String> warnings;
    private final ConfigReader in = new ConfigReader();

    private ConfigLoader(ConfigurationSection root, Predicate<Material> isItem, List<String> warnings) {
        this.root = root;
        this.isItem = isItem;
        this.warnings = warnings;
    }

    /**
     * Reports the problems of every section together, so they can be fixed in one go. What an admin
     * removed is off or vanilla, not what the jar's file says.
     *
     * @param isItem {@code Material::isItem}, which only works on a running server
     */
    public static PluginSettings load(ConfigurationSection root, Predicate<Material> isItem, List<String> warnings)
            throws ConfigException {
        return new ConfigLoader(root, isItem, warnings).load();
    }

    /** Settings that the jar's file does not spell out for every world, crop, animal or season. */
    public static Object example(String path, Configuration bundled) {
        Matcher own = OWN_ENTRY.matcher(path);
        if (own.matches()) {
            String option = own.group(2);
            if (option == null) {
                return bundled;
            }
            return switch (own.group(1)) {
                case "calendar.worlds" -> bundled.get("calendar.default." + option);
                case "announce.worlds" -> option.equals("worlds") ? null : bundled.get("announce." + option);
                case "farming.crops" -> option.startsWith("temperature")
                        ? bundled.get("wildlife." + option) : seasonExample(option);
                default -> seasonExample(option);
            };
        }
        String bonus = "farming.harvest-bonus.";
        return path.startsWith(bonus) ? seasonExample(path.substring(bonus.length())) : null;
    }

    private static Object seasonExample(String name) {
        return Arrays.stream(Season.values()).anyMatch(season -> key(season).equals(name)) ? 0.0 : null;
    }

    private PluginSettings load() throws ConfigException {
        PluginSettings settings = new PluginSettings(calendar(), climate(),
                new WeatherSettings(in.bool(root, "weather.enabled", true)),
                blockEffects(), farming(), wildlife(), weatherEvents(), rewards(),
                in.bool(root, "display.sidebar", false));
        if (!in.errors().isEmpty()) {
            throw new ConfigException(in.errors());
        }
        return settings;
    }

    private CalendarSettings calendar() {
        int ticksPerDay = in.integer(root, "ticks-per-day", 24000, 1);

        SeasonLengths defaultLengths = lengths(in.requiredSection(root, "calendar.default"));
        Map<String, SeasonLengths> worldLengths = new HashMap<>();
        sections("calendar.worlds").forEach((world, section) -> worldLengths.put(world, lengths(section)));

        Set<String> ignoredWorlds = new HashSet<>(names("ignored-worlds", List.of()));

        AnnounceSettings defaultAnnounce = new AnnounceSettings(
                in.bool(root, "announce.chat", true),
                in.bool(root, "announce.title", false),
                in.bool(root, "announce.sound", false));
        Map<String, AnnounceSettings> worldAnnounce = new HashMap<>();
        sections("announce.worlds").forEach((world, section) -> worldAnnounce.put(world, new AnnounceSettings(
                in.bool(section, "chat", defaultAnnounce.chat()),
                in.bool(section, "title", defaultAnnounce.title()),
                in.bool(section, "sound", defaultAnnounce.sound()))));

        return new CalendarSettings(ticksPerDay, defaultLengths, worldLengths, ignoredWorlds,
                defaultAnnounce, worldAnnounce);
    }

    private SeasonLengths lengths(ConfigurationSection section) {
        if (section == null) {
            return new SeasonLengths(6, 6, 6, 6);
        }
        return new SeasonLengths(
                in.integer(section, "spring-days", 6, 1),
                in.integer(section, "summer-days", 6, 1),
                in.integer(section, "autumn-days", 6, 1),
                in.integer(section, "winter-days", 6, 1));
    }

    private ClimateSettings climate() {
        Map<Season, SeasonClimateModifier> modifiers = new EnumMap<>(Season.class);
        for (Season season : Season.values()) {
            ConfigurationSection section = in.requiredSection(root, "climate.seasons." + key(season));
            if (section == null) {
                modifiers.put(season, new SeasonClimateModifier(0, 1));
                continue;
            }
            modifiers.put(season, new SeasonClimateModifier(
                    in.number(section, "temperature-delta", 0.0),
                    in.atLeastZero(section, "precipitation-modifier", 1.0)));
        }
        return new ClimateSettings(in.integer(root, "climate.transition-days", 2, 0), modifiers);
    }

    private BlockEffectSettings blockEffects() {
        String path = "block-effects.";
        return new BlockEffectSettings(
                in.bool(root, path + "enabled", true),
                in.integer(root, path + "interval-ticks", 20, 1),
                in.integer(root, path + "max-chunks-per-run", 10, 1),
                new BlockEffectSettings.Snow(
                        in.bool(root, path + "snow.enabled", true),
                        in.number(root, path + "snow.temperature-at-or-below", 0.15),
                        in.integer(root, path + "snow.max-layers", 4, 1, 8),
                        in.chance(root, path + "snow.chance-per-minute", 0.4),
                        in.bool(root, path + "snow.show-snowfall", true)),
                new BlockEffectSettings.Ice(
                        in.bool(root, path + "ice.enabled", true),
                        in.number(root, path + "ice.temperature-at-or-below", 0.05),
                        in.chance(root, path + "ice.chance-per-minute", 0.4),
                        in.bool(root, path + "ice.freeze-oceans", false)),
                new BlockEffectSettings.Leaves(
                        in.bool(root, path + "leaf-drop.enabled", true),
                        in.chance(root, path + "leaf-drop.chance-per-minute", 0.03),
                        in.chance(root, path + "leaf-drop.max-fraction", 0.5),
                        in.chance(root, path + "leaf-drop.regrow-chance-per-minute", 0.07),
                        in.chance(root, path + "leaf-drop.litter-chance", 0.3)));
    }

    private FarmingSettings farming() {
        Map<Material, Map<Season, Double>> cropMultipliers = new HashMap<>();
        Map<Material, TemperatureRange> cropTemperatures = new HashMap<>();
        sections("farming.crops").forEach((name, section) -> {
            String path = "farming.crops." + name;
            Material material = Material.matchMaterial(name);
            if (material == null) {
                in.error(path, "is not a known material");
                return;
            }
            if (!FarmingSettings.canGrow(material)) {
                warnings.add(path + " is not a block that grows, so it does nothing");
            }
            cropMultipliers.put(material, perSeason(section, MAX_RATE));
            TemperatureRange range = range(section, "temperature");
            if (range != null) {
                cropTemperatures.put(material, range);
            }
        });

        ConfigurationSection harvestBonus = in.section(root, "farming.harvest-bonus");
        return new FarmingSettings(cropMultipliers, cropTemperatures,
                in.between(root, "farming.default-multiplier", 1.0, 0, MAX_RATE),
                in.integer(root, "farming.greenhouse-roof-height", 12, 0),
                in.chance(root, "farming.frost-chance-per-minute", 0.07),
                in.bool(root, "farming.drought-dries-farmland", true),
                harvestBonus == null ? Map.of() : perSeason(harvestBonus, 1.0));
    }

    private WildlifeSettings wildlife() {
        Map<EntityType, Map<Season, Double>> breeding = new HashMap<>();
        sections("wildlife.breeding").forEach((name, section) -> {
            try {
                breeding.put(EntityType.valueOf(name.toUpperCase(Locale.ROOT)), perSeason(section, MAX_RATE));
            } catch (IllegalArgumentException e) {
                in.error("wildlife.breeding." + name, "is not a known entity type");
            }
        });
        TemperatureRange range = range(root, "wildlife.temperature");
        return new WildlifeSettings(breeding,
                in.between(root, "wildlife.default-multiplier", 1.0, 0, MAX_RATE),
                range == null ? ANY_TEMPERATURE : range);
    }

    private WeatherEventSettings weatherEvents() {
        String drought = "weather-events.drought.";
        String harsh = "weather-events.harsh-winter.";
        int droughtMin = in.integer(root, drought + "min-days", 3, 1);
        int harshMin = in.integer(root, harsh + "min-days", 3, 1);
        return new WeatherEventSettings(
                in.bool(root, "weather-events.enabled", false),
                in.chance(root, drought + "chance-per-day", 0.0),
                droughtMin, maxDays(drought, droughtMin),
                in.number(root, drought + "temperature-delta", 0.3),
                in.atLeastZero(root, drought + "precipitation-multiplier", 0.1),
                in.chance(root, harsh + "chance-per-day", 0.0),
                harshMin, maxDays(harsh, harshMin),
                in.number(root, harsh + "temperature-delta", -0.3),
                in.atLeastZero(root, harsh + "precipitation-multiplier", 1.5));
    }

    private int maxDays(String path, int minDays) {
        int maxDays = in.integer(root, path + "max-days", 7, 1);
        if (maxDays < minDays) {
            in.error(path + "max-days", "must not be less than min-days");
            return minDays;
        }
        return maxDays;
    }

    private RewardSettings rewards() {
        String path = "rewards.winter-fishing.";
        List<Material> treasure = new ArrayList<>();
        for (String name : names(path + "treasure", DEFAULT_TREASURE)) {
            Material material = Material.matchMaterial(name);
            if (material == null) {
                in.error(path + "treasure", "has an unknown material: " + name);
            } else if (material == Material.AIR || !isItem.test(material)) {
                in.error(path + "treasure", "has a material that is not an item: " + name);
            } else {
                treasure.add(material);
            }
        }
        return new RewardSettings(in.chance(root, path + "double-catch-chance", 0.25),
                in.chance(root, path + "treasure-chance", 0.05), treasure);
    }

    private static String key(Season season) {
        return season.name().toLowerCase(Locale.ROOT);
    }

    /** The named sections inside an optional section, such as one per world. */
    private Map<String, ConfigurationSection> sections(String path) {
        Map<String, ConfigurationSection> result = new HashMap<>();
        ConfigurationSection parent = in.section(root, path);
        if (parent != null) {
            for (String name : parent.getKeys(false)) {
                ConfigurationSection section = in.section(parent, name);
                if (section != null) {
                    result.put(name, section);
                }
            }
        }
        return result;
    }

    private List<String> names(String path, List<String> fallback) {
        List<?> list = in.list(root, path);
        return list == null ? fallback : list.stream().map(String::valueOf).toList();
    }

    /** Reads whichever seasons are present. */
    private Map<Season, Double> perSeason(ConfigurationSection section, double max) {
        Map<Season, Double> result = new EnumMap<>(Season.class);
        for (Season season : Season.values()) {
            double value = in.between(section, key(season), 0, 0, max);
            if (section.isSet(key(season))) {
                result.put(season, value);
            }
        }
        return result;
    }

    /** @return null if absent or invalid */
    private TemperatureRange range(ConfigurationSection parent, String key) {
        ConfigurationSection section = in.section(parent, key);
        if (section == null) {
            return null;
        }
        String path = ConfigReader.path(parent, key);
        boolean complete = true;
        for (String name : List.of("min", "ideal-min", "ideal-max", "max")) {
            if (!section.isSet(name)) {
                in.error(path + "." + name, "is missing");
                complete = false;
            } else if (!(section.get(name) instanceof Number)) {
                complete = false;
            }
        }
        double min = in.number(section, "min", 0);
        double idealMin = in.number(section, "ideal-min", 0);
        double idealMax = in.number(section, "ideal-max", 0);
        double max = in.number(section, "max", 0);
        if (!complete) {
            return null;
        }
        try {
            return new TemperatureRange(min, idealMin, idealMax, max);
        } catch (IllegalArgumentException e) {
            in.error(path, e.getMessage());
            return null;
        }
    }
}
