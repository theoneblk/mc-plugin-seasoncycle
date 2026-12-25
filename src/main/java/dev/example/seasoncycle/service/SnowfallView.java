package dev.example.seasoncycle.service;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Server;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Shows snow instead of rain to players where the season is cold enough for it but the biome
 * is not. Clients pick rain or snow from the biome alone, so this hides the rain for those
 * players and drops snowflakes around them. It changes nothing in the world.
 */
public final class SnowfallView {

    public static final int PERIOD_TICKS = 5;
    private static final int FLAKES = 45;
    private static final double RADIUS = 14;

    /** Players whose rain is hidden by us, so nobody else's weather override is undone. */
    private final Set<UUID> hidden = new HashSet<>();

    public void update(Player player, boolean snowing) {
        if (!snowing) {
            stop(player);
            return;
        }
        if (!hidden.contains(player.getUniqueId())) {
            if (player.getPlayerWeather() != null) {
                return;
            }
            player.setPlayerWeather(WeatherType.CLEAR);
            hidden.add(player.getUniqueId());
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        World world = player.getWorld();
        Location at = player.getLocation();
        for (int i = 0; i < FLAKES; i++) {
            double x = at.getX() + random.nextDouble(-RADIUS, RADIUS);
            double z = at.getZ() + random.nextDouble(-RADIUS, RADIUS);
            int blockX = (int) Math.floor(x);
            int blockZ = (int) Math.floor(z);
            if (!world.isChunkLoaded(blockX >> 4, blockZ >> 4)) {
                continue;
            }
            double y = at.getY() + random.nextDouble(-2, 10);
            // Only under open sky, so it never snows indoors.
            if (y > world.getHighestBlockYAt(blockX, blockZ) + 1) {
                player.spawnParticle(Particle.SNOWFLAKE, x, y, z, 0, 0, -0.1, 0, 1);
            }
        }
    }

    public void stop(Player player) {
        if (hidden.remove(player.getUniqueId())) {
            player.resetPlayerWeather();
        }
    }

    public void stopAll(Server server) {
        server.getOnlinePlayers().forEach(this::stop);
    }
}
