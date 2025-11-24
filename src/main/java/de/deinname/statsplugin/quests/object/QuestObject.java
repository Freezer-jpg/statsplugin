package de.deinname.statsplugin.quests.object;

import de.deinname.statsplugin.quests.area.QuestAreaAction;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public record QuestObject(
        String id,
        String name,
        Type type,
        String worldName,
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        boolean enabled,
        Display display,
        Interaction interaction,
        Gather gather,
        Visibility visibility,
        List<QuestAreaAction> onInteract,
        List<QuestAreaAction> onGather
) {
    public enum Type { ITEM_DISPLAY }
    public enum GatherMode { GLOBAL, PER_PLAYER }
    public enum VisibilityMode { ALWAYS, QUEST_STAGE }

    public record Display(String itemTemplateId, String material, ItemStack exactItem, float scale, boolean glowing) {
        public Display {
            exactItem = exactItem == null ? null : exactItem.clone();
        }
        @Override public ItemStack exactItem() {
            return exactItem == null ? null : exactItem.clone();
        }
    }
    public record Interaction(double range, boolean rightClick, boolean leftClick) {}
    public record Gather(boolean enabled, int respawnSeconds, GatherMode mode, boolean questOnly) {}
    public record Visibility(VisibilityMode mode, String questId, String stageId) {}

    public QuestObject {
        onInteract = onInteract == null ? List.of() : List.copyOf(onInteract);
        onGather = onGather == null ? List.of() : List.copyOf(onGather);
    }

    public Location location() {
        World world = Bukkit.getWorld(worldName);
        return world == null ? null : new Location(world, x, y, z, yaw, pitch);
    }

    public QuestObject withLocation(Location location) {
        return new QuestObject(id, name, type, location.getWorld().getName(),
                location.getX(), location.getY(), location.getZ(), location.getYaw(), location.getPitch(),
                enabled, display, interaction, gather, visibility, onInteract, onGather);
    }

    public QuestObject withEnabled(boolean value) {
        return new QuestObject(id, name, type, worldName, x, y, z, yaw, pitch,
                value, display, interaction, gather, visibility, onInteract, onGather);
    }

    public QuestObject withName(String value) {
        return copy(value, worldName, x, y, z, yaw, pitch, enabled, display, interaction, gather, visibility);
    }

    public QuestObject withCoordinates(double newX, double newY, double newZ) {
        return copy(name, worldName, newX, newY, newZ, yaw, pitch, enabled, display, interaction, gather, visibility);
    }

    public QuestObject withRotation(float newYaw, float newPitch) {
        return copy(name, worldName, x, y, z, newYaw, newPitch, enabled, display, interaction, gather, visibility);
    }

    public QuestObject withDisplay(Display value) {
        return copy(name, worldName, x, y, z, yaw, pitch, enabled, value, interaction, gather, visibility);
    }

    public QuestObject withInteraction(Interaction value) {
        return copy(name, worldName, x, y, z, yaw, pitch, enabled, display, value, gather, visibility);
    }

    public QuestObject withGather(Gather value) {
        return copy(name, worldName, x, y, z, yaw, pitch, enabled, display, interaction, value, visibility);
    }

    public QuestObject withVisibility(Visibility value) {
        return copy(name, worldName, x, y, z, yaw, pitch, enabled, display, interaction, gather, value);
    }

    private QuestObject copy(String newName, String newWorld, double newX, double newY, double newZ,
                             float newYaw, float newPitch, boolean newEnabled, Display newDisplay,
                             Interaction newInteraction, Gather newGather, Visibility newVisibility) {
        return new QuestObject(id, newName, type, newWorld, newX, newY, newZ, newYaw, newPitch,
                newEnabled, newDisplay, newInteraction, newGather, newVisibility, onInteract, onGather);
    }
}
