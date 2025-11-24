package de.deinname.statsplugin.teleporters;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.List;

public record TeleporterPoint(
        String id,
        String name,
        boolean enabled,
        String world,
        int x,
        int y,
        int z,
        float yaw,
        float pitch,
        Material icon,
        String iconTemplateId,
        UnlockMode unlockMode,
        boolean allowRightClickUnlock,
        boolean allowQuestUnlock,
        boolean allowAdminUnlock,
        int requiredLevel,
        String requiredQuest,
        RequiredQuestState requiredQuestState,
        List<String> completedQuests,
        long costBronze
) {
    public enum UnlockMode {
        RIGHT_CLICK,
        QUEST_ONLY,
        ADMIN_ONLY,
        AUTO_DISCOVER,
        DISABLED
    }

    public enum RequiredQuestState {
        ACTIVE,
        READY_TO_CLAIM,
        COMPLETED
    }

    public TeleporterPoint {
        icon = icon == null ? Material.ENDER_PEARL : icon;
        unlockMode = unlockMode == null ? UnlockMode.RIGHT_CLICK : unlockMode;
        completedQuests = completedQuests == null ? List.of() : List.copyOf(completedQuests);
        requiredLevel = Math.max(0, requiredLevel);
        costBronze = Math.max(0L, costBronze);
    }

    public TeleporterPoint(String id, String name, String world, int x, int y, int z,
                           float yaw, float pitch, Material icon) {
        this(id, name, true, world, x, y, z, yaw, pitch, icon, null,
                UnlockMode.RIGHT_CLICK, true, true, true,
                0, null, null, List.of(), 0L);
    }

    public String blockKey() {
        return world + ":" + x + ":" + y + ":" + z;
    }

    public Location destination() {
        World loadedWorld = Bukkit.getWorld(world);
        if (loadedWorld == null) return null;
        float safePitch = pitch < -45f || pitch > 45f ? 0f : pitch;
        return new Location(loadedWorld, x + 0.5, y + 1.0, z + 0.5, yaw, safePitch);
    }

    public TeleporterPoint withEnabled(boolean value) {
        return copy(name, value, world, x, y, z, yaw, pitch, icon, iconTemplateId,
                unlockMode, allowRightClickUnlock, allowQuestUnlock, allowAdminUnlock,
                requiredLevel, requiredQuest, requiredQuestState, completedQuests, costBronze);
    }

    public TeleporterPoint withName(String value) {
        return copy(value, enabled, world, x, y, z, yaw, pitch, icon, iconTemplateId,
                unlockMode, allowRightClickUnlock, allowQuestUnlock, allowAdminUnlock,
                requiredLevel, requiredQuest, requiredQuestState, completedQuests, costBronze);
    }

    public TeleporterPoint withLocation(Location location) {
        return copy(name, enabled, location.getWorld().getName(), location.getBlockX(),
                location.getBlockY() - 1, location.getBlockZ(), location.getYaw(), location.getPitch(),
                icon, iconTemplateId, unlockMode, allowRightClickUnlock, allowQuestUnlock,
                allowAdminUnlock, requiredLevel, requiredQuest, requiredQuestState,
                completedQuests, costBronze);
    }

    public TeleporterPoint withIcon(Material value) {
        return copy(name, enabled, world, x, y, z, yaw, pitch, value, iconTemplateId,
                unlockMode, allowRightClickUnlock, allowQuestUnlock, allowAdminUnlock,
                requiredLevel, requiredQuest, requiredQuestState, completedQuests, costBronze);
    }

    public TeleporterPoint withIconTemplateId(String value) {
        String normalized = value == null || value.isBlank() ? null : value;
        return copy(name, enabled, world, x, y, z, yaw, pitch, icon, normalized,
                unlockMode, allowRightClickUnlock, allowQuestUnlock, allowAdminUnlock,
                requiredLevel, requiredQuest, requiredQuestState, completedQuests, costBronze);
    }

    public TeleporterPoint withUnlockMode(UnlockMode value) {
        return copy(name, enabled, world, x, y, z, yaw, pitch, icon, iconTemplateId,
                value, allowRightClickUnlock, allowQuestUnlock, allowAdminUnlock,
                requiredLevel, requiredQuest, requiredQuestState, completedQuests, costBronze);
    }

    public TeleporterPoint withUnlockFlags(boolean rightClick, boolean quest, boolean admin) {
        return copy(name, enabled, world, x, y, z, yaw, pitch, icon, iconTemplateId,
                unlockMode, rightClick, quest, admin, requiredLevel, requiredQuest,
                requiredQuestState, completedQuests, costBronze);
    }

    public TeleporterPoint withRequirements(int level, String quest, RequiredQuestState state) {
        return copy(name, enabled, world, x, y, z, yaw, pitch, icon, iconTemplateId,
                unlockMode, allowRightClickUnlock, allowQuestUnlock, allowAdminUnlock,
                level, quest, state, completedQuests, costBronze);
    }

    public TeleporterPoint withCostBronze(long value) {
        return copy(name, enabled, world, x, y, z, yaw, pitch, icon, iconTemplateId,
                unlockMode, allowRightClickUnlock, allowQuestUnlock, allowAdminUnlock,
                requiredLevel, requiredQuest, requiredQuestState, completedQuests, value);
    }

    private TeleporterPoint copy(String newName, boolean newEnabled, String newWorld,
                                 int newX, int newY, int newZ, float newYaw, float newPitch,
                                 Material newIcon, String newIconTemplateId, UnlockMode newMode,
                                 boolean rightClick, boolean quest, boolean admin, int level,
                                 String requiredQuestId, RequiredQuestState questState,
                                 List<String> completed, long cost) {
        return new TeleporterPoint(id, newName, newEnabled, newWorld, newX, newY, newZ,
                newYaw, newPitch, newIcon, newIconTemplateId, newMode, rightClick, quest,
                admin, level, requiredQuestId, questState, completed, cost);
    }
}
