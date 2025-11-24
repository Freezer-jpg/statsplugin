package de.deinname.statsplugin.currency;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class CurrencyManager {
    private final Map<UUID, Long> balances = new HashMap<>();
    private final File file;
    private final YamlConfiguration config;
    private final CurrencyFormatter formatter;

    public CurrencyManager(JavaPlugin plugin) {
        file = new File(plugin.getDataFolder(), "coins.yml");
        if (!file.exists()) {
            try {
                file.getParentFile().mkdirs();
                file.createNewFile();
            } catch (IOException exception) {
                plugin.getLogger().warning("Could not create coins.yml: " + exception.getMessage());
            }
        }
        config = YamlConfiguration.loadConfiguration(file);
        formatter = new CurrencyFormatter(plugin);
        load();
    }

    private void load() {
        if (!config.isConfigurationSection("coins")) return;
        var section = config.getConfigurationSection("coins");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            try {
                balances.put(UUID.fromString(key), config.getLong("coins." + key, 0L));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void save() {
        config.options().setHeader(List.of(
                "This file is managed by the plugin.",
                "Do not edit while the server is running."));
        for (Map.Entry<UUID, Long> entry : balances.entrySet()) {
            config.set("coins." + entry.getKey(), entry.getValue());
        }
        try {
            config.save(file);
        } catch (IOException exception) {
            exception.printStackTrace();
        }
    }

    public long getBronze(UUID uuid) { return balances.getOrDefault(uuid, 0L); }
    public long getBronze(Player player) { return getBronze(player.getUniqueId()); }
    public void setBronze(UUID uuid, long amount) { balances.put(uuid, Math.max(0, amount)); }
    public void setBronze(Player player, long amount) { setBronze(player.getUniqueId(), amount); }

    public void addBronze(Player player, long amount) {
        if (amount > 0) setBronze(player, getBronze(player) + amount);
    }

    public boolean removeBronze(Player player, long amount) {
        if (amount <= 0) return true;
        long current = getBronze(player);
        if (current < amount) return false;
        setBronze(player, current - amount);
        return true;
    }

    public static long toBronze(long gold, long silver, long bronze) {
        return gold * 10_000L + silver * 100L + bronze;
    }

    public static long[] fromBronze(long total) {
        total = Math.max(0, total);
        return new long[]{total / 10_000L, total % 10_000L / 100L, total % 100L};
    }

    public long[] getGSB(Player player) { return fromBronze(getBronze(player)); }
    public String formatForScoreboard(Player player) { return formatter.legacy(getBronze(player)); }
    public CurrencyFormatter formatter() { return formatter; }
}
