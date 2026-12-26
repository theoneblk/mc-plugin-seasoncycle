package dev.example.seasoncycle.worldcore;

import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.SeasonMoment;
import dev.example.worldcore.api.ApiVersion;
import dev.example.worldcore.api.BackupPart;
import dev.example.worldcore.api.FailureLog;
import dev.example.worldcore.api.HistoryEvent;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.Namespace;
import dev.example.worldcore.api.Notice;
import dev.example.worldcore.api.PropertyKey;
import dev.example.worldcore.api.WorldCore;
import dev.example.worldcore.api.actionbar.ActionBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Shares each world's season, the temperature query and player messages with other plugins through
 * WorldCore, and reads which regions are greenhouses. An empty season means SeasonCycle does not track the world.
 *
 * <p>Every publishing method catches what WorldCore throws and logs it once per kind, so a WorldCore
 * failure never stops a season change.
 */
public final class WorldLink {

    private static final String NAMESPACE = "seasoncycle";
    private static final Key SIDEBAR = new Key(NAMESPACE, "season");
    private static final PropertyKey<String> SEASON =
            new PropertyKey<>(new Key(NAMESPACE, "season"), String.class);
    /** The same values as {@link WorldCore#TEMPERATURE}, for plugins that read the key from before it existed. */
    private static final Key TEMPERATURE = new Key(NAMESPACE, "temperature");
    private static final Key GREENHOUSE = new Key(NAMESPACE, "greenhouse");
    private static final Key SEASON_CHANGED = new Key(NAMESPACE, "season_changed");

    private final WorldCore core;
    private final Namespace namespace;
    private final FailureLog failures;

    private WorldLink(WorldCore core, Namespace namespace, Logger logger) {
        this.core = core;
        this.namespace = namespace;
        this.failures = new FailureLog(logger);
    }

    /**
     * Connects to WorldCore, which {@code depend} in plugin.yml enables first, then claims the
     * {@code seasoncycle} namespace and registers the temperature query.
     *
     * @param plugin this plugin
     * @param temperatures answers the temperature query; WorldCore may ask before the seasons are
     *     loaded, so it must answer empty until then
     * @return the link
     * @throws IllegalStateException if WorldCore did not start, its API version is incompatible, or it
     *     refuses the namespace claim or the query registration
     */
    public static WorldLink connect(Plugin plugin, TemperatureSource temperatures) {
        WorldCore service = WorldCore.connect(plugin, ApiVersion.CURRENT);
        Namespace namespace = service.claim(plugin);
        try {
            namespace.registerQuery(WorldCore.TEMPERATURE, temperatures::at);
            namespace.registerQuery(TEMPERATURE, temperatures::at);
        } catch (RuntimeException e) {
            throw new IllegalStateException("WorldCore refused SeasonCycle's temperature query ("
                    + e + ").", e);
        }
        return new WorldLink(service, namespace, plugin.getLogger());
    }

    /** Publishes a world's season, or clears it when SeasonCycle does not track the world. */
    public void publishSeason(World world, Optional<Season> season) {
        failures.run("publish a season", () -> {
            if (season.isPresent()) {
                namespace.setProperty(world.getUID(), SEASON, label(season.get()));
            } else {
                namespace.clearProperty(world.getUID(), SEASON);
            }
        });
    }

    /** Called after {@link #publishSeason} for a change, before the change is announced to other plugins. */
    public void seasonChanged(World world, Season previous, Season season) {
        failures.run("record a season change", () -> {
            long now = System.currentTimeMillis();
            namespace.record(new HistoryEvent(world.getUID(), SEASON_CHANGED, now,
                    label(previous) + " -> " + label(season), world.getUID() + ":" + now));
        });
    }

    /** Shows a short message to a player; {@code id} names the kind of message, so a newer one replaces an older one. */
    public void showMessage(Player player, String id, Component text) {
        failures.run("show a message on the action bar", () -> core.actionBar().show(new Key(NAMESPACE, id), player.getUniqueId(), text, ActionBar.NORMAL));
    }

    private static String label(Season season) {
        return season.name().toLowerCase(Locale.ROOT);
    }

    /** Whether a region covering the block is tagged {@code seasoncycle:greenhouse}. */
    public boolean isGreenhouse(World world, int x, int y, int z) {
        return failures.get("read the region tags", () -> core.regionsAt(world.getUID(), x, y, z).stream()
                    .anyMatch(region -> core.tags(region.id()).contains(GREENHOUSE)),
                false);
    }

    /** Adds the plugin's database to WorldCore's backups. */
    public void includeInBackup(Plugin plugin, BackupPart part) {
        core.includeInBackup(plugin, part);
    }

    /** Shows the season in the shared sidebar. */
    public void showSeason(Player player, SeasonMoment moment) {
        failures.run("show the season", () -> core.sidebar().setSection(SIDEBAR, player.getUniqueId(), Component.text("SeasonCycle", NamedTextColor.GOLD),
                    List.of(Component.text("Season: " + moment.season()),
                            Component.text("Day " + (moment.day() + 1) + " of " + moment.length()))));
    }

    /** Takes the season out of the shared sidebar. */
    public void hideSeason(Player player) {
        failures.run("hide the season", () -> core.sidebar().clearSection(SIDEBAR, player.getUniqueId()));
    }

    /** Tells players something; WorldCore decides who sees it. */
    public void publish(Notice notice) {
        failures.run("publish a notice", () -> core.publish(notice));
    }
}
