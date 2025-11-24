package de.deinname.statsplugin.teleporters;

import org.bukkit.Material;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * Stores teleporter definitions in teleporters.yml
 */
public final class TeleporterStore {

    private final JavaPlugin plugin;
    private final File file;
    private final Map<String, TeleporterPoint> map = new LinkedHashMap<>();

    public TeleporterStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "teleporters.yml");
    }

    public void load() {
        map.clear();
        if (!file.exists()) return;

        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yml.getConfigurationSection("teleporters");
        if (root == null) return;

        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;

            String name = s.getString("name", id);
            String world = s.getString("world", "world");
            int x = s.getInt("x", 0);
            int y = s.getInt("y", 64);
            int z = s.getInt("z", 0);
            float yaw = (float) s.getDouble("yaw", 0.0);
            float pitch = (float) s.getDouble("pitch", 0.0);

            boolean enabled = s.getBoolean("enabled", true);
            String iconRaw = s.isConfigurationSection("icon")
                    ? s.getString("icon.material", "ENDER_PEARL")
                    : s.getString("icon", "ENDER_PEARL");
            String iconTemplateId = s.getString("icon.itemTemplateId");
            Material icon = Material.matchMaterial(iconRaw);
            if (icon == null) {
                plugin.getLogger().warning("[StatsPlugin] teleporters.yml at teleporters." + id
                        + ".icon: invalid material '" + iconRaw + "'; using ENDER_PEARL");
                icon = Material.ENDER_PEARL;
            }
            if (Bukkit.getWorld(world) == null) {
                plugin.getLogger().warning("[StatsPlugin] teleporters.yml at teleporters." + id
                        + ".world: world '" + world + "' is not loaded");
            }
            if (iconTemplateId != null && !iconTemplateId.isBlank()
                    && plugin.getConfig().getItemStack("saved-items." + iconTemplateId) == null) {
                plugin.getLogger().warning("[StatsPlugin] teleporters.yml at teleporters." + id
                        + ".icon.itemTemplateId: unknown template '" + iconTemplateId
                        + "'; using icon.material");
            }

            TeleporterPoint.UnlockMode unlockMode = enumValue(
                    TeleporterPoint.UnlockMode.class,
                    s.getString("unlock.mode", "RIGHT_CLICK"),
                    TeleporterPoint.UnlockMode.RIGHT_CLICK,
                    id, "unlock.mode");
            boolean allowRightClick = s.getBoolean("unlock.allowRightClick", true);
            boolean allowQuest = s.getBoolean("unlock.allowQuest", true);
            boolean allowAdmin = s.getBoolean("unlock.allowAdmin", true);
            int configuredLevel = s.getInt("requirements.requiredLevel", 0);
            if (configuredLevel < 0) {
                plugin.getLogger().warning("[StatsPlugin] teleporters.yml at teleporters." + id
                        + ".requirements.requiredLevel: negative value; using 0");
            }
            int requiredLevel = Math.max(0, configuredLevel);
            String requiredQuest = blankToNull(s.getString("requirements.requiredQuest"));
            TeleporterPoint.RequiredQuestState requiredQuestState = enumValue(
                    TeleporterPoint.RequiredQuestState.class,
                    s.getString("requirements.requiredQuestState"),
                    null, id, "requirements.requiredQuestState");
            List<String> completedQuests = s.getStringList("requirements.completedQuests");
            validateQuestReference(id, "requirements.requiredQuest", requiredQuest);
            for (String questId : completedQuests) {
                validateQuestReference(id, "requirements.completedQuests", questId);
            }
            long bronze = Math.max(0L, s.getLong("cost.bronze", 0));
            long silver = Math.max(0L, s.getLong("cost.silver", 0));
            long gold = Math.max(0L, s.getLong("cost.gold", 0));
            long totalCost = gold * 10_000L + silver * 100L + bronze;
            if (plugin.getConfig().getBoolean("debug.teleporters", false)) {
                plugin.getLogger().info("[Teleporters] loaded id=" + id + " costBronze=" + totalCost);
            }

            map.put(id, new TeleporterPoint(id, name, enabled, world, x, y, z, yaw, pitch,
                    icon, iconTemplateId, unlockMode, allowRightClick, allowQuest, allowAdmin,
                    requiredLevel, requiredQuest, requiredQuestState, completedQuests, totalCost));
        }
    }

    public void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.options().setHeader(List.of(
                "Teleporter definitions used by the teleporter menu and admin command.",
                "Each entry defines an id, name, world location, facing, and icon material."
        ));
        for (TeleporterPoint tp : map.values()) {
            String base = "teleporters." + tp.id();
            yml.set(base + ".name", tp.name());
            yml.set(base + ".enabled", tp.enabled());
            yml.set(base + ".world", tp.world());
            yml.set(base + ".x", tp.x());
            yml.set(base + ".y", tp.y());
            yml.set(base + ".z", tp.z());
            yml.set(base + ".yaw", tp.yaw());
            yml.set(base + ".pitch", tp.pitch());
            yml.set(base + ".icon.material", tp.icon().name());
            yml.set(base + ".icon.itemTemplateId", tp.iconTemplateId() == null ? "" : tp.iconTemplateId());
            yml.set(base + ".unlock.mode", tp.unlockMode().name());
            yml.set(base + ".unlock.allowRightClick", tp.allowRightClickUnlock());
            yml.set(base + ".unlock.allowQuest", tp.allowQuestUnlock());
            yml.set(base + ".unlock.allowAdmin", tp.allowAdminUnlock());
            yml.set(base + ".requirements.requiredLevel", tp.requiredLevel());
            yml.set(base + ".requirements.requiredQuest", tp.requiredQuest() == null ? "" : tp.requiredQuest());
            yml.set(base + ".requirements.requiredQuestState",
                    tp.requiredQuestState() == null ? "" : tp.requiredQuestState().name());
            yml.set(base + ".requirements.completedQuests", tp.completedQuests());
            yml.set(base + ".cost.bronze", tp.costBronze() % 100L);
            yml.set(base + ".cost.silver", (tp.costBronze() / 100L) % 100L);
            yml.set(base + ".cost.gold", tp.costBronze() / 10_000L);
        }

        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save teleporters.yml: " + e.getMessage());
        }
    }

    public Collection<TeleporterPoint> all() {
        return new ArrayList<>(map.values());
    }

    public Optional<TeleporterPoint> get(String id) {
        return Optional.ofNullable(map.get(id));
    }

    public void upsert(TeleporterPoint tp) {
        map.put(tp.id(), tp);
        save();
    }

    public boolean delete(String id) {
        TeleporterPoint removed = map.remove(id);
        save();
        return removed != null;
    }

    public Set<String> ids() {
        return new LinkedHashSet<>(map.keySet());
    }

    private <T extends Enum<T>> T enumValue(Class<T> type, String value, T fallback,
                                             String teleporterId, String path) {
        if (value == null || value.isBlank()) return fallback;
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("[StatsPlugin] teleporters.yml at teleporters."
                    + teleporterId + "." + path + ": invalid value '" + value + "'");
            return fallback;
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private void validateQuestReference(String teleporterId, String path, String questId) {
        if (questId == null || questId.isBlank()) return;
        File questsFile = new File(plugin.getDataFolder(), "quests.yml");
        YamlConfiguration quests = YamlConfiguration.loadConfiguration(questsFile);
        if (!quests.isConfigurationSection("quests." + questId)) {
            plugin.getLogger().warning("[StatsPlugin] teleporters.yml at teleporters."
                    + teleporterId + "." + path + ": unknown quest '" + questId + "'");
        }
    }
}
