package dev.example.seasoncycle.worldcore;

import java.util.OptionalDouble;
import java.util.UUID;

/**
 * The temperature WorldCore's query reports, without any WorldCore type. Empty where SeasonCycle has no
 * answer. Called on the main thread.
 */
@FunctionalInterface
public interface TemperatureSource {

    OptionalDouble at(UUID world, int x, int y, int z);
}
