package dev.example.seasoncycle.event;

import dev.example.seasoncycle.domain.Season;
import org.bukkit.World;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Fired exactly once, on the main thread, when a registered world's season changes. */
public final class SeasonTransitionEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final World world;
    private final Season newSeason;

    public SeasonTransitionEvent(World world, Season newSeason) {
        this.world = world;
        this.newSeason = newSeason;
    }

    public World getWorld() {
        return world;
    }

    public Season getNewSeason() {
        return newSeason;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
