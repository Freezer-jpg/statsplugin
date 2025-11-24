package de.deinname.statsplugin.quests.area;

import org.bukkit.Location;

import java.util.List;

public record QuestArea(
        String id,
        String name,
        String worldName,
        Shape shape,
        double x1,
        double y1,
        double z1,
        double x2,
        double y2,
        double z2,
        boolean enabled,
        List<QuestAreaAction> onEnter,
        List<QuestAreaAction> onExit,
        boolean oncePerPlayer,
        int cooldownSeconds
) {
    public enum Shape {
        CUBOID
    }

    public QuestArea {
        onEnter = onEnter == null ? List.of() : List.copyOf(onEnter);
        onExit = onExit == null ? List.of() : List.copyOf(onExit);
    }

    public boolean contains(Location location) {
        if (!enabled || location == null || location.getWorld() == null
                || !location.getWorld().getName().equals(worldName)) return false;
        return location.getX() >= Math.min(x1, x2) && location.getX() <= Math.max(x1, x2)
                && location.getY() >= Math.min(y1, y2) && location.getY() <= Math.max(y1, y2)
                && location.getZ() >= Math.min(z1, z2) && location.getZ() <= Math.max(z1, z2);
    }

    public Location center(org.bukkit.World world) {
        return new Location(world, (x1 + x2) / 2.0, (y1 + y2) / 2.0, (z1 + z2) / 2.0);
    }

    public QuestArea withPos1(Location location) {
        return new QuestArea(id, name, location.getWorld().getName(), shape,
                location.getX(), location.getY(), location.getZ(), x2, y2, z2,
                enabled, onEnter, onExit, oncePerPlayer, cooldownSeconds);
    }

    public QuestArea withPos2(Location location) {
        return new QuestArea(id, name, location.getWorld().getName(), shape,
                x1, y1, z1, location.getX(), location.getY(), location.getZ(),
                enabled, onEnter, onExit, oncePerPlayer, cooldownSeconds);
    }

    public QuestArea withEnabled(boolean value) {
        return new QuestArea(id, name, worldName, shape, x1, y1, z1, x2, y2, z2,
                value, onEnter, onExit, oncePerPlayer, cooldownSeconds);
    }
}
