package dev.example.seasoncycle.domain;

import org.bukkit.Material;

import java.util.List;

/** Extra fishing rewards available only in cold places during winter. */
public record RewardSettings(double winterDoubleCatchChance, double winterTreasureChance,
        List<Material> winterTreasure) {
}
