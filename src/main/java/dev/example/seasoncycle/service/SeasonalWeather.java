package dev.example.seasoncycle.service;

import dev.example.seasoncycle.service.WeatherSpellModel.Spell;
import org.bukkit.GameRules;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.persistence.PersistentDataType;

/**
 * Applies {@link WeatherSpellModel} to a world's weather timer. It only ever
 * changes how long the current spell has left, never the weather itself: the
 * server still starts and ends every storm, so this cannot trigger itself.
 *
 * <p>The factor already applied to the current spell is kept in the world's own
 * persistent data, next to the timer the server saves there, so a restart
 * neither scales a spell twice nor forgets it. A world without that entry has
 * weather SeasonCycle did not time (set by a command or another plugin, or from
 * before it was installed), which is left alone.
 */
public final class SeasonalWeather {

    private static final NamespacedKey FACTOR = new NamespacedKey("seasoncycle", "weather_factor");

    /** Whether this world has a natural weather cycle that is currently running. */
    public boolean hasWeatherCycle(World world) {
        World.Environment environment = world.getEnvironment();
        return environment != World.Environment.NETHER
                && environment != World.Environment.THE_END
                && world.hasSkyLight()
                && Boolean.TRUE.equals(world.getGameRuleValue(GameRules.ADVANCE_WEATHER));
    }

    /** Takes over a spell whose length the server has just picked. */
    public void beginSpell(World world, double modifier) {
        if (!canAdjust(world)) {
            release(world);
            return;
        }
        apply(world, 1.0, modifier);
    }

    /** Brings the current spell in line with a possibly changed modifier, if SeasonCycle timed it. */
    public void refresh(World world, double modifier) {
        Double applied = world.getPersistentDataContainer().get(FACTOR, PersistentDataType.DOUBLE);
        if (applied != null && applied > 0 && canAdjust(world)) {
            apply(world, applied, modifier);
        }
    }

    /** Leaves the current spell to whoever set it. */
    public void release(World world) {
        world.getPersistentDataContainer().remove(FACTOR);
    }

    private boolean canAdjust(World world) {
        // A positive clear-weather duration is "/weather clear" (or a plugin's equivalent) running.
        return hasWeatherCycle(world) && world.getClearWeatherDuration() <= 0
                && world.getWeatherDuration() > 0;
    }

    private void apply(World world, double appliedFactor, double modifier) {
        int remaining = world.getWeatherDuration();
        Spell spell = WeatherSpellModel.rescale(world.hasStorm(), remaining, appliedFactor, modifier);
        if (spell.remainingTicks() != remaining) {
            world.setWeatherDuration(spell.remainingTicks());
        }
        world.getPersistentDataContainer().set(FACTOR, PersistentDataType.DOUBLE, spell.factor());
    }
}
