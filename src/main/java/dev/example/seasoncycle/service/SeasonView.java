package dev.example.seasoncycle.service;

import dev.example.seasoncycle.config.PluginSettings;
import dev.example.seasoncycle.domain.Season;
import org.bukkit.World;

import java.util.Optional;

/** What gameplay listeners need to know about the season, and nothing else. */
public interface SeasonView {

    /** The settings in force now; do not keep a reference, because a reload replaces them. */
    PluginSettings settings();

    /** This world's season, or empty if SeasonCycle does not affect the world. */
    Optional<Season> seasonIn(World world);

    /**
     * Temperature at a block, including season and weather event; vanilla's in an untracked world.
     * Main thread only. In an unloaded chunk the server works the biome out from the world's
     * generator, which neither loads nor generates the chunk. Checked against Paper 26.1.2.
     */
    double temperatureAt(World world, int x, int y, int z);

    boolean isDrought(World world);
}
