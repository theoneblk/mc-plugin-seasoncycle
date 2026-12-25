package dev.example.seasoncycle.service;

import org.bukkit.World;

import java.util.OptionalDouble;
import java.util.UUID;
import java.util.function.Function;

/**
 * The temperature other plugins read through WorldCore. Unlike {@link SeasonState#temperatureAt}, it gives
 * no answer where SeasonCycle does not control the temperature, so it never reports vanilla's value.
 */
public final class SeasonTemperatures {

    private final Function<UUID, World> worlds;
    private final SeasonState state;

    public SeasonTemperatures(Function<UUID, World> worlds, SeasonState state) {
        this.worlds = worlds;
        this.state = state;
    }

    /**
     * @return the temperature at a block, or empty if the world is not loaded, SeasonCycle does not track it,
     *     or the block's chunk is not loaded (reading it would load or generate the chunk)
     */
    public OptionalDouble at(UUID worldId, int x, int y, int z) {
        World world = worlds.apply(worldId);
        if (world == null || !world.isChunkLoaded(x >> 4, z >> 4) || state.calendarFor(world).isEmpty()) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(state.temperatureAt(world, x, y, z));
    }
}
