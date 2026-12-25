package dev.example.seasoncycle.domain;

import java.util.Map;
import java.util.Set;

public record CalendarSettings(
        int ticksPerDay,
        SeasonLengths defaultLengths,
        Map<String, SeasonLengths> worldLengths,
        Set<String> ignoredWorlds,
        AnnounceSettings defaultAnnounce,
        Map<String, AnnounceSettings> worldAnnounce) {

    public SeasonLengths lengthsFor(String worldName) {
        return worldLengths.getOrDefault(worldName, defaultLengths);
    }

    public AnnounceSettings announceFor(String worldName) {
        return worldAnnounce.getOrDefault(worldName, defaultAnnounce);
    }

    public boolean isIgnored(String worldName) {
        return ignoredWorlds.contains(worldName);
    }
}
