package de.deinname.statsplugin.mobs.mobspawnpoint;

import de.deinname.statsplugin.mobs.CustomMobType;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class YamlMobSpawnStore implements MobSpawnStore {

    private final JavaPlugin plugin;
    private final File file;

    private final Map<String, MobSpawnPoint> map = new LinkedHashMap<>();

    public YamlMobSpawnStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "mobspawns.yml");
    }

    @Override
    public void load() {
        map.clear();
        if (!file.exists()) return;

        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yml.getConfigurationSection("spawnpoints");
        if (root == null) return;

        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;

            String mobId = s.getString("mobId", "wild_boar");
            int level = s.getInt("level", 1);

            String world = s.getString("world", "world");
            double x = s.getDouble("x", 0.0);
            double y = s.getDouble("y", 0.0);
            double z = s.getDouble("z", 0.0);

            double home = s.getDouble("home", 10.0);
            double leash = s.getDouble("leash", Math.max(25.0, home));

            int maxAlive = s.getInt("maxAlive", 2);
            int delay = s.getInt("delay", 20);

            String aiProfile = s.getString("aiProfile", "vanilla");
            String assistMode = s.getString("assistMode", "vanilla");
            double assistRange = s.getDouble("assistRange", 12.0);

            boolean enabled = s.getBoolean("enabled", true);

            if (CustomMobType.byId(mobId) == null) {
                plugin.getLogger().warning("[StatsPlugin] mobspawns.yml at spawnpoints." + id
                        + ".mobId: unknown custom mob id '" + mobId + "'");
            }
            if (Bukkit.getWorld(world) == null) {
                plugin.getLogger().warning("[StatsPlugin] mobspawns.yml at spawnpoints." + id
                        + ".world: world '" + world + "' is not loaded");
            }
            if (level < 1 || maxAlive < 0 || delay < 0 || home < 0 || leash < 0 || assistRange < 0) {
                plugin.getLogger().warning("[StatsPlugin] mobspawns.yml at spawnpoints." + id
                        + ": level/radius/count/delay values must not be negative");
            }

            MobSpawnPoint sp = new MobSpawnPoint(
                    id, mobId, level,
                    world, x, y, z,
                    home, leash,
                    maxAlive, delay,
                    aiProfile, assistMode, assistRange,
                    enabled
            );

            map.put(id, sp);
        }
    }

    @Override
    public void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.options().setHeader(List.of(
                "Mob spawnpoint definitions. Managed by /mobsp.",
                "Fields: mobId, level, world/x/y/z, home, leash, maxAlive, delay, aiProfile, assistMode, assistRange, enabled."
        ));

        for (MobSpawnPoint sp : map.values()) {
            String base = "spawnpoints." + sp.id();

            yml.set(base + ".mobId", sp.mobId());
            yml.set(base + ".level", sp.level());

            yml.set(base + ".world", sp.worldName());
            yml.set(base + ".x", sp.x());
            yml.set(base + ".y", sp.y());
            yml.set(base + ".z", sp.z());

            yml.set(base + ".home", sp.homeRadius());
            yml.set(base + ".leash", sp.leashRadius());

            yml.set(base + ".maxAlive", sp.maxAlive());
            yml.set(base + ".delay", sp.respawnDelaySeconds());

            yml.set(base + ".aiProfile", sp.aiProfile());
            yml.set(base + ".assistMode", sp.assistMode());
            yml.set(base + ".assistRange", sp.assistRange());

            yml.set(base + ".enabled", sp.enabled());
        }

        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save mobspawns.yml: " + e.getMessage());
        }
    }

    @Override
    public Collection<MobSpawnPoint> all() {
        return new ArrayList<>(map.values());
    }

    @Override
    public Optional<MobSpawnPoint> get(String id) {
        return Optional.ofNullable(map.get(id));
    }

    @Override
    public MobSpawnPoint create(MobSpawnPoint point) {
        map.put(point.id(), point);
        save();
        return point;
    }

    @Override
    public void upsert(MobSpawnPoint point) {
        map.put(point.id(), point);
        save();
    }

    @Override
    public boolean delete(String id) {
        MobSpawnPoint removed = map.remove(id);
        save();
        return removed != null;
    }

    @Override
    public String nextId() {
        int max = 0;
        for (String id : map.keySet()) {
            if (!id.startsWith("sp_")) continue;
            try {
                int n = Integer.parseInt(id.substring(3));
                if (n > max) max = n;
            } catch (Exception ignored) {}
        }
        return "sp_" + (max + 1);
    }
}
