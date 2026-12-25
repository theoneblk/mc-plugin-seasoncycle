package dev.example.seasoncycle;

import dev.example.seasoncycle.config.ConfigLoader;
import dev.example.seasoncycle.config.PluginSettings;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigFile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;

/** Reads config files the way the plugin does, but takes every material for an item. */
public final class TestConfig {

    private TestConfig() {
    }

    public static ConfigFile.Loaded<PluginSettings> load(YamlConfiguration config) throws ConfigException {
        return load(config.saveToString(), material -> true);
    }

    public static ConfigFile.Loaded<PluginSettings> load(String yaml, Predicate<Material> isItem)
            throws ConfigException {
        return ConfigFile.parse(yaml, bundled(), ConfigLoader::example,
                (config, warnings) -> ConfigLoader.load(config, isItem, warnings));
    }

    public static String bundled() {
        try {
            return Files.readString(Path.of("src/main/resources/config.yml"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
