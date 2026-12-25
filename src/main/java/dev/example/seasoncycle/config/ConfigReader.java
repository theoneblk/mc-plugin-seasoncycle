package dev.example.seasoncycle.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads config values and checks their range. A value of the wrong type is read as if it were absent,
 * because {@code ConfigFile} already reports it.
 *
 * <p>After an error the fallback is returned, so one mistake is reported once and reading goes on.
 */
final class ConfigReader {

    private final List<String> errors = new ArrayList<>();

    List<String> errors() {
        return errors;
    }

    void error(String path, String problem) {
        errors.add(path + " " + problem);
    }

    static String path(ConfigurationSection parent, String key) {
        String base = parent.getCurrentPath();
        return base == null || base.isEmpty() ? key : base + "." + key;
    }

    /** @return the raw value, or null if absent */
    private Object value(ConfigurationSection parent, String key) {
        return parent.isSet(key) ? parent.get(key) : null;
    }

    /** @return null if absent */
    ConfigurationSection section(ConfigurationSection parent, String key) {
        return value(parent, key) instanceof ConfigurationSection section ? section : null;
    }

    /** As {@link #section}, but one that must be there. */
    ConfigurationSection requiredSection(ConfigurationSection parent, String key) {
        if (!parent.isSet(key)) {
            error(path(parent, key), "is missing");
        }
        return section(parent, key);
    }

    boolean bool(ConfigurationSection parent, String key, boolean fallback) {
        return value(parent, key) instanceof Boolean value ? value : fallback;
    }

    double number(ConfigurationSection parent, String key, double fallback) {
        return number(parent, key, fallback, -Double.MAX_VALUE, Double.MAX_VALUE, "must be a number");
    }

    double atLeastZero(ConfigurationSection parent, String key, double fallback) {
        return number(parent, key, fallback, 0, Double.MAX_VALUE, "must be a number, 0 or higher");
    }

    double between(ConfigurationSection parent, String key, double fallback, double min, double max) {
        return number(parent, key, fallback, min, max, "must be a number between " + min + " and " + max);
    }

    double chance(ConfigurationSection parent, String key, double fallback) {
        return between(parent, key, fallback, 0, 1);
    }

    private double number(ConfigurationSection parent, String key, double fallback, double min, double max,
            String problem) {
        if (!(value(parent, key) instanceof Number number) || !Double.isFinite(number.doubleValue())) {
            return fallback;
        }
        if (number.doubleValue() >= min && number.doubleValue() <= max) {
            return number.doubleValue();
        }
        error(path(parent, key), problem);
        return fallback;
    }

    int integer(ConfigurationSection parent, String key, int fallback, int min) {
        return integer(parent, key, fallback, min, Integer.MAX_VALUE, "must be a whole number, " + min + " or higher");
    }

    int integer(ConfigurationSection parent, String key, int fallback, int min, int max) {
        return integer(parent, key, fallback, min, max, "must be a whole number between " + min + " and " + max);
    }

    private int integer(ConfigurationSection parent, String key, int fallback, int min, int max, String problem) {
        double value = number(parent, key, fallback, min, max, problem);
        if (value != Math.rint(value)) {
            error(path(parent, key), problem);
            return fallback;
        }
        return (int) value;
    }

    /** @return null if absent */
    List<?> list(ConfigurationSection parent, String key) {
        return value(parent, key) instanceof List<?> list ? list : null;
    }
}
