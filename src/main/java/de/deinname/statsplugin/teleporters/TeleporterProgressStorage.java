package de.deinname.statsplugin.teleporters;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * Stores which teleporters a player has unlocked.
 */
public final class TeleporterProgressStorage {

    private final JavaPlugin plugin;
    private final File file;
    private final Map<UUID, Set<String>> unlocked = new HashMap<>();

    public TeleporterProgressStorage(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "teleporter_progress.yml");
    }

    public void load() {
        unlocked.clear();
        if (!file.exists()) return;

        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        if (!yml.isConfigurationSection("players")) return;

        var sec = yml.getConfigurationSection("players");
        if (sec == null) return;

        for (String uuidStr : sec.getKeys(false)) {
            UUID uuid;
            try { uuid = UUID.fromString(uuidStr); } catch (Exception ex) { continue; }

            List<String> list = yml.getStringList("players." + uuidStr + ".unlocked");
            if (list == null || list.isEmpty()) continue;
            unlocked.put(uuid, new LinkedHashSet<>(list));
        }
    }

    public void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.options().setHeader(List.of(
                "This file is managed by the plugin.",
                "Do not edit while the server is running."
        ));
        for (var e : unlocked.entrySet()) {
            yml.set("players." + e.getKey() + ".unlocked", new ArrayList<>(e.getValue()));
        }
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save teleporter_progress.yml: " + e.getMessage());
        }
    }

    public boolean isUnlocked(UUID uuid, String teleporterId) {
        return unlocked.getOrDefault(uuid, Set.of()).contains(teleporterId);
    }

    public boolean isUnlocked(Player player, String teleporterId) {
        return isUnlocked(player.getUniqueId(), teleporterId);
    }

    public Set<String> unlockedIds(UUID uuid) {
        return Collections.unmodifiableSet(unlocked.getOrDefault(uuid, Set.of()));
    }

    public boolean unlock(UUID uuid, String teleporterId) {
        Set<String> set = unlocked.computeIfAbsent(uuid, k -> new LinkedHashSet<>());
        boolean added = set.add(teleporterId);
        if (added) save();
        return added;
    }

    public boolean unlock(Player player, String teleporterId) {
        return unlock(player.getUniqueId(), teleporterId);
    }

    public boolean lock(UUID uuid, String teleporterId) {
        Set<String> set = unlocked.get(uuid);
        if (set == null) return false;
        boolean removed = set.remove(teleporterId);
        if (set.isEmpty()) unlocked.remove(uuid);
        if (removed) save();
        return removed;
    }

    public boolean lock(Player player, String teleporterId) {
        return lock(player.getUniqueId(), teleporterId);
    }

    public boolean resetAll(UUID uuid) {
        boolean removed = unlocked.remove(uuid) != null;
        if (removed) save();
        return removed;
    }
}
