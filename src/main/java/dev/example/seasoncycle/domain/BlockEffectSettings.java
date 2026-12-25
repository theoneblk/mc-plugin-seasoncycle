package dev.example.seasoncycle.domain;

/**
 * Rates are averages per minute (1200 ticks) of season time for each spot. They do not
 * depend on how often a chunk gets its turn, so a busy server has the same seasons.
 */
public record BlockEffectSettings(
        boolean enabled,
        int intervalTicks,
        int maxChunksPerRun,
        Snow snow,
        Ice ice,
        Leaves leaves) {

    /** @param showSnowfall whether players see snow where a cold season overrides a rainy biome */
    public record Snow(boolean enabled, double threshold, int maxLayers, double perMinute,
            boolean showSnowfall) {

        public Snow {
            if (maxLayers < 1 || maxLayers > 8) {
                throw new IllegalArgumentException("snow.max-layers must be between 1 and 8");
            }
            requireChance(perMinute, "snow.chance-per-minute");
        }
    }

    public record Ice(boolean enabled, double threshold, double perMinute, boolean freezeOceans) {

        public Ice {
            requireChance(perMinute, "ice.chance-per-minute");
        }
    }

    /** @param maxFraction the share of leaf columns that may lose their top leaf each autumn */
    public record Leaves(boolean enabled, double dropPerMinute, double maxFraction,
            double regrowPerMinute, double litterChance) {

        public Leaves {
            requireChance(dropPerMinute, "leaf-drop.chance-per-minute");
            requireChance(maxFraction, "leaf-drop.max-fraction");
            requireChance(regrowPerMinute, "leaf-drop.regrow-chance-per-minute");
            requireChance(litterChance, "leaf-drop.litter-chance");
        }
    }

    public BlockEffectSettings {
        if (intervalTicks < 1) {
            throw new IllegalArgumentException("interval-ticks must be at least 1");
        }
        if (maxChunksPerRun < 1) {
            throw new IllegalArgumentException("max-chunks-per-run must be at least 1");
        }
    }

    private static void requireChance(double chance, String name) {
        if (!(chance >= 0 && chance <= 1)) {
            throw new IllegalArgumentException(name + " must be between 0 and 1");
        }
    }
}
