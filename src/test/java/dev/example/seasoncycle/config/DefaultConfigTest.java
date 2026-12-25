package dev.example.seasoncycle.config;

import dev.example.seasoncycle.TestConfig;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.SeasonMoment;
import dev.example.seasoncycle.service.ClimateModel;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigFile;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The config.yml shipped in the jar must pass the plugin's own validation. */
class DefaultConfigTest {

    private final YamlConfiguration config =
            YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));

    private ConfigFile.Loaded<PluginSettings> loadText(String yaml) throws ConfigException {
        return TestConfig.load(yaml, material -> true);
    }

    private static List<String> errorsWith(String key, Object value) {
        YamlConfiguration broken = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        broken.set(key, value);
        return assertThrows(ConfigException.class, () -> TestConfig.load(broken), key + ": " + value).errors();
    }

    @Test
    void theShippedFileLoadsWithoutWarnings() throws ConfigException {
        assertEquals(List.of(), loadText(TestConfig.bundled()).warnings());
    }

    @Test
    void sidebarCanBeDisabled() throws ConfigException {
        assertTrue(loadText(config.saveToString()).settings().sidebar());
        config.set("display.sidebar", false);
        assertFalse(loadText(config.saveToString()).settings().sidebar());
    }

    @Test
    void aYamlMistakeIsAnErrorRatherThanAnEmptyConfig() {
        ConfigException e = assertThrows(ConfigException.class,
                () -> loadText("ignored-worlds: [lobby\nconfig-version: 2\n"));
        assertTrue(e.errors().getFirst().startsWith("not valid YAML"), e.getMessage());
        assertThrows(ConfigException.class, () -> loadText(""), "an emptied file has no seasons");
    }

    @Test
    void valuesOfTheWrongKindAreErrorsNamingTheKey() {
        Map<String, Object> mistakes = new LinkedHashMap<>();
        mistakes.put("climate.transition-days", "fast");
        mistakes.put("calendar.default.winter-days", 2.5);
        mistakes.put("calendar.worlds", 5);
        mistakes.put("ignored-worlds", "world_flat");
        mistakes.put("weather.enabled", "sometimes");
        mistakes.put("weather-events", true);
        mistakes.put("weather-events.drought.precipitation-multiplier", -3);
        mistakes.put("weather-events.drought.max-days", 1);
        mistakes.put("climate.seasons.winter", null);
        mistakes.put("climate.seasons.winter.temperature-delta", Double.NaN);
        mistakes.put("block-effects.enabled", "nope");
        mistakes.put("block-effects.snow.max-layers", 9);
        mistakes.put("farming.crops.wheat.summer", "lots");
        mistakes.put("farming.crops.wheat.temperature.max", null);
        mistakes.forEach((key, value) -> {
            List<String> errors = errorsWith(key, value);
            assertEquals(1, errors.size(), errors.toString());
            assertTrue(errors.getFirst().startsWith(key), errors.toString());
        });
    }

    @Test
    void typosAreWarnings() throws ConfigException {
        config.set("farming.crops.wheat.sumer", 2.0);
        config.set("farming.crops.stone.summer", 2.0);
        config.set("wether.enabled", false);
        config.set("calendar.worlds.lobby.spring-days", 3);
        List<String> warnings = TestConfig.load(config).warnings();
        assertEquals(3, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).startsWith("farming.crops.wheat.sumer "));
        assertTrue(warnings.get(1).startsWith("wether "));
        assertTrue(warnings.get(2).startsWith("farming.crops.stone "));
    }

    /** Files from config-version 1 lack the newer sections and have options that are gone. */
    @Test
    void olderFilesStillLoad() throws ConfigException {
        for (String key : List.of("weather", "rewards", "wildlife.temperature", "farming.harvest-bonus")) {
            config.set(key, null);
        }
        config.set("config-version", 1);
        config.set("climate.region-size-chunks", 4);
        ConfigFile.Loaded<PluginSettings> loaded = TestConfig.load(config);
        assertTrue(loaded.settings().weather().enabled());
        assertEquals(3, loaded.settings().rewards().winterTreasure().size());
        assertEquals(2, loaded.warnings().size(), loaded.warnings().toString());
    }

    /** The point of the defaults: seasons must be visible where most players live. */
    @Test
    void defaultWinterReachesTemperateBiomesAndSparesDeserts() throws ConfigException {
        PluginSettings settings = TestConfig.load(config).settings();
        // Biome temperatures are floats in the game.
        double plains = at(settings, 0.8f, Season.WINTER);
        double desert = at(settings, 2.0f, Season.WINTER);
        assertTrue(plains <= settings.blockEffects().snow().threshold());
        assertTrue(at(settings, 0.7f, Season.WINTER) <= settings.blockEffects().ice().threshold());
        assertTrue(at(settings, 0.8f, Season.SPRING) > settings.blockEffects().snow().threshold());

        var farming = settings.farming();
        assertEquals(0.0, farming.growthRate(Material.WHEAT, Season.WINTER, plains));
        assertTrue(farming.isFrozen(Material.WHEAT, plains));
        assertEquals(1.0, farming.growthRate(Material.WHEAT, Season.WINTER, desert));
        assertTrue(farming.growthRate(Material.WHEAT, Season.SUMMER, at(settings, 0.8f, Season.SUMMER)) > 1);
        assertEquals(Material.MELON_STEM, farming.cropFor(Material.MELON));
        assertEquals(3, settings.rewards().winterTreasure().size());
    }

    @Test
    void badNewOptionsAreReportedByPath() {
        YamlConfiguration broken = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        broken.set("farming.crops.wheat.temperature.min", 9);
        broken.set("farming.frost-chance-per-minute", 2);
        ConfigException e = assertThrows(ConfigException.class, () -> TestConfig.load(broken));
        assertEquals(2, e.errors().size());
        assertTrue(e.errors().getFirst().startsWith("farming.crops.wheat.temperature"));
    }

    /** A block such as water has no item, so dropping it would fail each time it was caught. */
    @Test
    void treasureThatIsNotAnItemIsAnError() {
        config.set("rewards.winter-fishing.treasure", List.of("water", "air", "blue_ice"));
        ConfigException e = assertThrows(ConfigException.class,
                () -> TestConfig.load(config.saveToString(), material -> material != Material.WATER));
        assertEquals(2, e.errors().size(), e.getMessage());
        assertTrue(e.errors().getFirst().endsWith("not an item: water"), e.getMessage());
    }

    @Test
    void problemsInDifferentSectionsAreReportedTogether() {
        YamlConfiguration broken = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        broken.set("calendar.default.spring-days", 0);
        broken.set("wildlife.breeding.cow.spring", 9);
        ConfigException e = assertThrows(ConfigException.class, () -> TestConfig.load(broken));
        assertEquals(2, e.errors().size());
    }

    @Test
    void removingATemperatureRangeTurnsItOff() throws Exception {
        YamlConfiguration own = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        own.set("farming.crops.wheat.temperature", null);
        own.set("wildlife.temperature", null);
        PluginSettings settings = loadText(own.saveToString()).settings();
        assertEquals(1.0, settings.farming().growthRate(Material.WHEAT, Season.WINTER, -5));
        assertEquals(0.0, settings.farming().growthRate(Material.CARROTS, Season.WINTER, -5));
        assertEquals(1.0, settings.wildlife().temperature().suitability(-5));
    }

    private static double at(PluginSettings settings, float biome, Season season) {
        return ClimateModel.compute(biome, new SeasonMoment(season, 3, 6), settings.climate()).temperature();
    }
}
