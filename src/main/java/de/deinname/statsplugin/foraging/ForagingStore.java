package de.deinname.statsplugin.foraging;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class ForagingStore {
    private final JavaPlugin plugin;
    private final File file;
    private final Map<String, ForagingResource> resources = new LinkedHashMap<>();
    private final Map<String, ForagingZone> zones = new LinkedHashMap<>();
    private YamlConfiguration yaml;

    public ForagingStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "foraging.yml");
    }

    public void load() {
        if (!file.exists()) {
            plugin.saveResource("foraging.yml", false);
        }
        resources.clear();
        zones.clear();
        yaml = YamlConfiguration.loadConfiguration(file);
        PlayerForaging.configure(
                yaml.getInt("foraging.progression.maxLevel", 100),
                yaml.getDouble("foraging.progression.xpBase", 50.0),
                yaml.getDouble("foraging.progression.xpMultiplier", 1.12));
        PlayerForaging.configureStats(
                yaml.getDouble("foraging.stats.baseForagingPower", 1.0),
                yaml.getDouble("foraging.stats.baseForagingSpeed", 1.0),
                yaml.getDouble("foraging.stats.baseForagingFortune", 0.0));
        loadResources();
        loadZones();
    }

    private void loadResources() {
        ConfigurationSection root = yaml.getConfigurationSection("foraging.resources");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) continue;
            Set<Material> logs = materials(section.getStringList("logBlocks"), true);
            Set<Material> leaves = materials(section.getStringList("leafBlocks"), true);
            if (logs.isEmpty()) continue;
            List<ForagingResource.Drop> drops = new ArrayList<>();
            for (Map<?, ?> raw : section.getMapList("drops")) {
                ForagingResource.Drop.Type type;
                try {
                    type = ForagingResource.Drop.Type.valueOf(string(raw.get("type"), "VANILLA").toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                Material material = Material.matchMaterial(string(raw.get("material"), ""));
                String templateId = string(raw.get("templateId"), null);
                if (type == ForagingResource.Drop.Type.VANILLA && material == null) continue;
                int min = Math.max(1, number(raw.get("minAmount"), 1));
                int max = Math.max(min, number(raw.get("maxAmount"), min));
                drops.add(new ForagingResource.Drop(type, material, templateId,
                        min, max, Math.max(0, Math.min(100, decimal(raw.get("chance"), 100)))));
            }
            ConfigurationSection detect = section.getConfigurationSection("treeDetection");
            resources.put(id, new ForagingResource(id, section.getString("name", readable(id)),
                    section.getBoolean("enabled", true), logs, leaves,
                    new LinkedHashSet<>(section.getStringList("requiredToolTypes")),
                    Math.max(1, section.getInt("requirements.requiredForagingLevel", 1)),
                    Math.max(0, section.getDouble("requirements.requiredForagingPower", 1.0)),
                    Math.max(0.05, section.getDouble("chopping.seconds", 5.0)),
                    Math.max(0, section.getDouble("chopping.foragingXp", 0)),
                    Math.max(0, section.getDouble("chopping.playerXp", 0)),
                    Math.max(1, detect == null ? 80 : detect.getInt("maxLogs", 80)),
                    Math.max(0, detect == null ? 180 : detect.getInt("maxLeaves", 180)),
                    Math.max(1, detect == null ? 8 : detect.getInt("logSearchRadius", 8)),
                    Math.max(1, detect == null ? 6 : detect.getInt("leafSearchRadius", 6)),
                    Math.max(1, detect == null ? 3 : detect.getInt("leafSeedRadius", 3)),
                    Math.max(1, detect == null ? 10 : detect.getInt("maxLeafRadiusFromClickedLog",
                            detect.getInt("leafSearchRadius", 10))),
                    Math.max(1, detect == null ? 6 : detect.getInt("maxDistanceFromAnyDetectedLog", 6)),
                    detect != null && detect.getBoolean("requireLeavesNearby", false),
                    detect == null || detect.getBoolean("includeLeavesInRespawn", true),
                    detect == null || detect.getBoolean("removeLeavesOnHarvest", true),
                    detect == null || detect.getBoolean("preferNaturalLeaves", true),
                    detect == null || detect.getBoolean("useMinecraftLeafDistanceIfAvailable", true),
                    Math.max(1, detect == null ? 6 : detect.getInt("maxMinecraftLeafDistance", 6)),
                    Math.max(1, section.getInt("respawnSeconds", 60)), drops));
        }
    }

    private void loadZones() {
        ConfigurationSection root = yaml.getConfigurationSection("foragingZones");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) continue;
            String world = section.getString("world");
            if (world == null || Bukkit.getWorld(world) == null) continue;
            zones.put(id, new ForagingZone(id, section.getString("name", readable(id)),
                    section.getBoolean("enabled", true), world,
                    section.getInt("pos1.x"), section.getInt("pos1.y"), section.getInt("pos1.z"),
                    section.getInt("pos2.x"), section.getInt("pos2.y"), section.getInt("pos2.z"),
                    new LinkedHashSet<>(section.getStringList("allowedResources")),
                    section.getBoolean("settings.allowOnlyListedResources", true),
                    Math.max(0, section.getInt("requirements.requiredLevel", 0)),
                    blank(section.getString("requirements.requiredQuest")),
                    Math.max(0.1, section.getDouble("settings.respawnMultiplier", 1.0)),
                    Math.max(0, section.getDouble("settings.xpMultiplier", 1.0)),
                    Math.max(0, section.getDouble("settings.dropMultiplier", 1.0))));
        }
    }

    private Set<Material> materials(List<String> values, boolean blocksOnly) {
        Set<Material> output = new LinkedHashSet<>();
        for (String value : values) {
            Material material = Material.matchMaterial(value);
            if (material != null && (!blocksOnly || material.isBlock())) output.add(material);
        }
        return output;
    }

    public void save() {
        try {
            yaml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("[Foraging] Could not save foraging.yml: " + ex.getMessage());
        }
    }

    public void set(String path, Object value) {
        yaml.set(path, value);
        save();
        load();
    }

    public void deleteZone(String id) {
        set("foragingZones." + id, null);
    }

    public void deleteResource(String id) {
        set("foraging.resources." + id, null);
    }

    public Collection<ForagingResource> resources() { return List.copyOf(resources.values()); }
    public Collection<ForagingZone> zones() { return List.copyOf(zones.values()); }
    public Optional<ForagingResource> resource(String id) { return Optional.ofNullable(resources.get(id)); }
    public Optional<ForagingZone> zone(String id) { return Optional.ofNullable(zones.get(id)); }
    public Set<String> resourceIds() { return Set.copyOf(resources.keySet()); }
    public Set<String> zoneIds() { return Set.copyOf(zones.keySet()); }
    public YamlConfiguration yaml() { return yaml; }

    public List<String> validate() {
        List<String> issues = new ArrayList<>();
        resources.values().forEach(resource -> {
            if (resource.logBlocks().isEmpty()) issues.add("Resource " + resource.id() + " has no log blocks.");
            if (resource.seconds() <= 0) issues.add("Resource " + resource.id() + " has invalid chopping seconds.");
        });
        zones.values().forEach(zone -> {
            if (zone.allowedResources().isEmpty()) issues.add("Zone " + zone.id() + " has no allowed resources.");
        });
        return issues;
    }

    private String string(Object value, String fallback) { return value == null ? fallback : String.valueOf(value); }
    private String blank(String value) { return value == null || value.isBlank() ? null : value; }
    private int number(Object value, int fallback) {
        if (value instanceof Number number) return number.intValue();
        try { return value == null ? fallback : (int) Math.round(Double.parseDouble(String.valueOf(value))); }
        catch (NumberFormatException ex) { return fallback; }
    }
    private double decimal(Object value, double fallback) {
        if (value instanceof Number number) return number.doubleValue();
        try { return value == null ? fallback : Double.parseDouble(String.valueOf(value)); }
        catch (NumberFormatException ex) { return fallback; }
    }
    private String readable(String id) {
        String value = id.replace('_', ' ');
        return value.isEmpty() ? id : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }
}
