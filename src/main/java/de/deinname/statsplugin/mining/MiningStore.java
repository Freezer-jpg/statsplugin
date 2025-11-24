package de.deinname.statsplugin.mining;

import org.bukkit.Material;
import org.bukkit.Bukkit;
import org.bukkit.block.data.BlockData;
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

public final class MiningStore {
    private final JavaPlugin plugin;
    private final File file;
    private final Map<String, MiningResource> resources = new LinkedHashMap<>();
    private final Map<String, List<BlockSignature>> resourceBlocks = new LinkedHashMap<>();
    private final Map<String, BlockData> replacementBlockData = new LinkedHashMap<>();
    private final Map<String, MiningZone> zones = new LinkedHashMap<>();
    private YamlConfiguration yaml;

    public MiningStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "mining.yml");
    }

    public void load() {
        resources.clear();
        resourceBlocks.clear();
        replacementBlockData.clear();
        zones.clear();
        yaml = YamlConfiguration.loadConfiguration(file);
        PlayerMining.configureStats(
                yaml.getDouble("mining.stats.baseBreakingPower", 1.0),
                yaml.getDouble("mining.stats.baseMiningSpeed", 1.0),
                yaml.getDouble("mining.stats.baseMiningLuck", 0.0));
        loadResources();
        loadZones();
        loadLegacyResources();
    }

    private void loadResources() {
        ConfigurationSection root = yaml.getConfigurationSection("mining.resources");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) continue;
            Set<Material> blocks = new LinkedHashSet<>();
            List<BlockSignature> signatures = new ArrayList<>();
            List<?> rawBlocks = section.getList("blocks", List.of());
            for (Object rawBlock : rawBlocks) {
                BlockSignature signature = parseBlockSignature(id, rawBlock);
                if (signature == null) continue;
                blocks.add(signature.material());
                signatures.add(signature);
            }
            if (blocks.isEmpty()) {
                warn("mining.resources." + id + ".blocks", "resource has no valid blocks");
                continue;
            }
            List<MiningResource.Drop> drops = new ArrayList<>();
            for (Map<?, ?> raw : section.getMapList("drops")) {
                String typeText = string(raw.get("type"), "VANILLA");
                MiningResource.Drop.Type type;
                try {
                    type = MiningResource.Drop.Type.valueOf(typeText.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ex) {
                    warn("mining.resources." + id + ".drops", "invalid drop type " + typeText);
                    continue;
                }
                Material material = Material.matchMaterial(string(raw.get("material"), ""));
                String templateId = string(raw.get("templateId"), null);
                if (type == MiningResource.Drop.Type.VANILLA && material == null) {
                    warn("mining.resources." + id + ".drops", "invalid vanilla material");
                    continue;
                }
                if (type == MiningResource.Drop.Type.ITEM_TEMPLATE
                        && (templateId == null || plugin.getConfig().getItemStack("saved-items." + templateId) == null)) {
                    warn("mining.resources." + id + ".drops", "unknown templateId " + templateId);
                }
                int legacyAmount = Math.max(1, number(raw.get("amount"), 1));
                Object rawMin = raw.containsKey("minAmount") ? raw.get("minAmount") : raw.get("min");
                Object rawMax = raw.containsKey("maxAmount") ? raw.get("maxAmount") : raw.get("max");
                int minAmount;
                int maxAmount;
                if (rawMin == null && rawMax != null) {
                    minAmount = maxAmount = Math.max(1, number(rawMax, legacyAmount));
                } else if (rawMax == null && rawMin != null) {
                    minAmount = maxAmount = Math.max(1, number(rawMin, legacyAmount));
                } else {
                    minAmount = Math.max(1, number(rawMin, legacyAmount));
                    maxAmount = Math.max(1, number(rawMax, legacyAmount));
                }
                if (minAmount > maxAmount) {
                    int swap = minAmount;
                    minAmount = maxAmount;
                    maxAmount = swap;
                    warn("mining.resources." + id + ".drops", "minAmount exceeded maxAmount; values swapped");
                }
                drops.add(new MiningResource.Drop(type, material, templateId,
                        minAmount, maxAmount,
                        Math.max(0, Math.min(100, decimal(raw.get("chance"), 100)))));
            }
            Material displayBlock = Material.matchMaterial(section.getString("displayBlock", blocks.iterator().next().name()));
            Material replacementBlock = Material.matchMaterial(section.getString("replacementBlock",
                    section.getString("placeholder", "BEDROCK")));
            BlockData replacementData = parseBlockData(section.getString("replacementBlockData"));
            resources.put(id, new MiningResource(id, section.getString("name", readable(id)),
                    section.getBoolean("enabled", true), blocks,
                    displayBlock == null ? blocks.iterator().next() : displayBlock, drops,
                    Math.max(0, section.getDouble("mining.playerXp", section.getDouble("xp", 0))),
                    Math.max(0, section.getDouble("mining.miningXp", section.getDouble("miningXp", 0))),
                    Math.max(1, section.getInt("respawnSeconds",
                            yaml.getInt("mining.settings.defaultRespawnSeconds", 30))),
                    Math.max(0, section.getDouble("requirements.requiredBreakingPower",
                            section.getDouble("requiredMiningPower", 1))),
                    Math.max(1, section.getInt("requirements.requiredMiningLevel",
                            section.getInt("requiredMiningLevel", 1))),
                    new LinkedHashSet<>(section.contains("requirements.requiredToolTypes")
                            ? section.getStringList("requirements.requiredToolTypes")
                            : section.getStringList("requiredToolTypes")),
                    replacementBlock == null ? Material.BEDROCK : replacementBlock,
                    Math.max(0.05, section.getDouble("mining.miningSeconds",
                            section.getDouble("mining.baseTimeSeconds",
                                    section.getDouble("baseTimeSeconds", 1))))));
            resourceBlocks.put(id, List.copyOf(signatures));
            if (replacementData != null) replacementBlockData.put(id, replacementData);
        }
    }

    private BlockSignature parseBlockSignature(String resourceId, Object rawBlock) {
        if (rawBlock instanceof String value) {
            Material material = Material.matchMaterial(value);
            if (material == null || !material.isBlock()) {
                warn("mining.resources." + resourceId + ".blocks", "invalid block material " + value);
                return null;
            }
            return new BlockSignature(material, null);
        }
        if (rawBlock instanceof Map<?, ?> map) {
            String materialText = string(map.get("material"), "");
            Material material = Material.matchMaterial(materialText);
            if (material == null || !material.isBlock()) {
                warn("mining.resources." + resourceId + ".blocks", "invalid block material " + materialText);
                return null;
            }
            return new BlockSignature(material, blank(string(map.get("blockData"), null)));
        }
        warn("mining.resources." + resourceId + ".blocks", "invalid block entry " + rawBlock);
        return null;
    }

    private BlockData parseBlockData(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            return Bukkit.createBlockData(text);
        } catch (IllegalArgumentException ex) {
            warn("replacementBlockData", "invalid blockData " + text);
            return null;
        }
    }

    private void loadZones() {
        ConfigurationSection root = yaml.getConfigurationSection("miningZones");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) continue;
            String world = section.getString("world");
            if (world == null || world.isBlank()) {
                warn("miningZones." + id + ".world", "missing world");
                continue;
            }
            if (Bukkit.getWorld(world) == null) {
                warn("miningZones." + id + ".world", "unknown world " + world);
                continue;
            }
            if (!section.isConfigurationSection("pos1") || !section.isConfigurationSection("pos2")) {
                warn("miningZones." + id, "missing pos1 or pos2");
                continue;
            }
            zones.put(id, new MiningZone(id, section.getString("name", readable(id)),
                    section.getBoolean("enabled", true), world,
                    section.getInt("pos1.x"), section.getInt("pos1.y"), section.getInt("pos1.z"),
                    section.getInt("pos2.x"), section.getInt("pos2.y"), section.getInt("pos2.z"),
                    new LinkedHashSet<>(section.getStringList("allowedResources")),
                    section.getBoolean("settings.allowOnlyListedResources", true),
                    section.getBoolean("settings.requireZone", true),
                    Math.max(0.1, section.getDouble("settings.respawnMultiplier", 1)),
                    Math.max(0, section.getDouble("settings.miningXpMultiplier", 1)),
                    Math.max(0.1, section.getDouble("settings.breakTimeMultiplier", 1)),
                    Math.max(0, section.getInt("requirements.requiredPlayerLevel",
                            section.getInt("requirements.requiredLevel", 0))),
                    Math.max(0, section.getInt("requirements.requiredMiningLevel", 0)),
                    blank(section.getString("requirements.requiredQuest")),
                    blank(section.getString("requirements.requiredQuestState"))));
        }
    }

    private void loadLegacyResources() {
        ConfigurationSection root = plugin.getConfig().getConfigurationSection("mining.blocks");
        if (root == null) return;
        for (String materialName : root.getKeys(false)) {
            Material block = Material.matchMaterial(materialName);
            ConfigurationSection section = root.getConfigurationSection(materialName);
            if (block == null || section == null) continue;
            List<MiningResource.Drop> drops = new ArrayList<>();
            for (Map<?, ?> raw : section.getMapList("drops")) {
                Material material = Material.matchMaterial(string(raw.get("item"), ""));
                if (material != null) {
                    int min = Math.max(1, number(raw.get("min"), 1));
                    int max = Math.max(min, number(raw.get("max"), min));
                    drops.add(new MiningResource.Drop(MiningResource.Drop.Type.VANILLA,
                            material, null, min, max, 100));
                }
            }
            String id = materialName.toLowerCase(Locale.ROOT);
            boolean covered = resources.values().stream().anyMatch(resource -> resource.blocks().contains(block));
            if (covered) continue;
            Material replacement = Material.matchMaterial(section.getString("placeholder", "BEDROCK"));
            resources.putIfAbsent(id, new MiningResource(id, readable(id), true, Set.of(block), block, drops, 0,
                    section.getDouble("mining_xp", 0), Math.max(1, section.getInt("respawn", 5)),
                    1, Math.max(1, plugin.getConfig().getInt("mining.required_mining_level", 1)),
                    Set.of("PICKAXE"), replacement == null ? Material.BEDROCK : replacement, 1));
            resourceBlocks.putIfAbsent(id, List.of(new BlockSignature(block, null)));
        }
        if (!root.getKeys(false).isEmpty()) {
            plugin.getLogger().warning("[Mining] Legacy progression.yml mining.blocks remain supported. "
                    + "Move resources to mining.yml when convenient.");
        }
    }

    public void save() {
        try {
            yaml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("[Mining] Could not save mining.yml: " + ex.getMessage());
        }
    }

    public Collection<MiningResource> resources() { return List.copyOf(resources.values()); }
    public Collection<MiningZone> zones() { return List.copyOf(zones.values()); }
    public Optional<MiningResource> resource(String id) { return Optional.ofNullable(resources.get(id)); }
    public Optional<MiningZone> zone(String id) { return Optional.ofNullable(zones.get(id)); }
    public Optional<BlockData> replacementBlockData(String resourceId) {
        return Optional.ofNullable(replacementBlockData.get(resourceId));
    }
    public boolean matchesBlock(MiningResource resource, Material material, BlockData blockData) {
        List<BlockSignature> signatures = resourceBlocks.get(resource.id());
        if (signatures == null || signatures.isEmpty()) {
            return resource.blocks().contains(material);
        }
        for (BlockSignature signature : signatures) {
            if (signature.matches(material, blockData)) return true;
        }
        return false;
    }
    public Set<String> resourceIds() { return Set.copyOf(resources.keySet()); }
    public Set<String> zoneIds() { return Set.copyOf(zones.keySet()); }
    public Set<String> itemTemplateIds() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("saved-items");
        return section == null ? Set.of() : Set.copyOf(section.getKeys(false));
    }
    public YamlConfiguration yaml() { return yaml; }

    public void set(String path, Object value) {
        yaml.set(path, value);
        save();
        load();
    }

    public void deleteZone(String id) {
        set("miningZones." + id, null);
    }

    public void deleteResource(String id) {
        set("mining.resources." + id, null);
    }

    public List<String> validate() {
        List<String> issues = new ArrayList<>();
        ConfigurationSection resourceRoot = yaml.getConfigurationSection("mining.resources");
        if (resourceRoot != null) {
            for (String id : resourceRoot.getKeys(false)) {
                ConfigurationSection section = resourceRoot.getConfigurationSection(id);
                if (section == null) continue;
                if (section.getStringList("blocks").isEmpty()) {
                    issues.add("Resource " + id + " has no blocks.");
                }
                if (section.getDouble("mining.miningSeconds",
                        section.getDouble("mining.baseTimeSeconds", 0)) <= 0) {
                    issues.add("Resource " + id + " has invalid miningSeconds.");
                }
                List<Map<?, ?>> drops = section.getMapList("drops");
                for (int index = 0; index < drops.size(); index++) {
                    Map<?, ?> drop = drops.get(index);
                    int legacy = number(drop.get("amount"), 1);
                    int min = number(drop.get("minAmount"), number(drop.get("min"), legacy));
                    int max = number(drop.get("maxAmount"), number(drop.get("max"), legacy));
                    double chance = decimal(drop.get("chance"), 100);
                    if (min <= 0 || max < min) {
                        issues.add("Resource " + id + " drop " + index + " has invalid amount range.");
                    }
                    if (chance < 0 || chance > 100) {
                        issues.add("Resource " + id + " drop " + index + " has invalid chance.");
                    }
                    String type = string(drop.get("type"), "VANILLA").toUpperCase(Locale.ROOT);
                    if (type.equals("VANILLA")
                            && Material.matchMaterial(string(drop.get("material"), "")) == null) {
                        issues.add("Resource " + id + " drop " + index + " has invalid material.");
                    }
                    if (type.equals("ITEM_TEMPLATE")) {
                        String templateId = string(drop.get("templateId"), "");
                        if (templateId.isBlank()
                                || plugin.getConfig().getItemStack("saved-items." + templateId) == null) {
                            issues.add("Resource " + id + " drop " + index
                                    + " has unknown template " + templateId + ".");
                        }
                    }
                }
            }
        }
        ConfigurationSection zoneRoot = yaml.getConfigurationSection("miningZones");
        if (zoneRoot != null) {
            for (String id : zoneRoot.getKeys(false)) {
                ConfigurationSection section = zoneRoot.getConfigurationSection(id);
                if (section == null) continue;
                String world = section.getString("world");
                if (world == null || Bukkit.getWorld(world) == null) issues.add("Zone " + id + " has invalid world.");
                if (!section.isConfigurationSection("pos1") || !section.isConfigurationSection("pos2")) {
                    issues.add("Zone " + id + " is missing pos1/pos2.");
                }
                for (String resourceId : section.getStringList("allowedResources")) {
                    if (!resources.containsKey(resourceId)) issues.add("Zone " + id + " references unknown resource " + resourceId + ".");
                }
            }
        }
        return issues;
    }

    public int cleanupInvalid() {
        int removed = 0;
        ConfigurationSection resourceRoot = yaml.getConfigurationSection("mining.resources");
        if (resourceRoot != null) {
            for (String id : new ArrayList<>(resourceRoot.getKeys(false))) {
                ConfigurationSection section = resourceRoot.getConfigurationSection(id);
                if (section == null) continue;
                boolean hasValidBlock = section.getStringList("blocks").stream()
                        .map(Material::matchMaterial).anyMatch(material -> material != null && material.isBlock());
                if (!hasValidBlock) {
                    yaml.set("mining.resources." + id, null);
                    removed++;
                }
            }
        }
        ConfigurationSection zoneRoot = yaml.getConfigurationSection("miningZones");
        if (zoneRoot != null) {
            for (String id : new ArrayList<>(zoneRoot.getKeys(false))) {
                ConfigurationSection section = zoneRoot.getConfigurationSection(id);
                if (section == null) continue;
                String world = section.getString("world");
                if (world == null || Bukkit.getWorld(world) == null
                        || !section.isConfigurationSection("pos1")
                        || !section.isConfigurationSection("pos2")) {
                    yaml.set("miningZones." + id, null);
                    removed++;
                }
            }
        }
        if (removed > 0) {
            save();
            load();
        }
        return removed;
    }

    private void warn(String path, String message) {
        plugin.getLogger().warning("[StatsPlugin] mining.yml at " + path + ": " + message);
    }
    private String string(Object value, String fallback) { return value == null ? fallback : String.valueOf(value); }
    private int number(Object value, int fallback) {
        if (value instanceof Number number) return number.intValue();
        try { return value == null ? fallback : (int) Math.round(Double.parseDouble(String.valueOf(value))); }
        catch (NumberFormatException ex) { return fallback; }
    }
    private double decimal(Object value, double fallback) {
        try { return value == null ? fallback : Double.parseDouble(String.valueOf(value)); }
        catch (NumberFormatException ex) { return fallback; }
    }
    private String blank(String value) { return value == null || value.isBlank() ? null : value; }
    private String readable(String id) {
        String[] parts = id.toLowerCase(Locale.ROOT).split("_");
        StringBuilder output = new StringBuilder();
        for (String part : parts) {
            if (!output.isEmpty()) output.append(' ');
            output.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return output.toString();
    }

    private record BlockSignature(Material material, String blockData) {
        private boolean matches(Material candidateMaterial, BlockData candidateData) {
            if (material != candidateMaterial) return false;
            if (blockData == null || blockData.isBlank()) return true;
            if (candidateData == null) return false;
            return blockData.equals(candidateData.getAsString())
                    || blockData.equals(candidateData.getAsString(false));
        }
    }
}
