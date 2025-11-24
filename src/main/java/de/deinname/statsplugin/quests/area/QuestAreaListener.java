package de.deinname.statsplugin.quests.area;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

public final class QuestAreaListener implements Listener {
    private final QuestAreaManager areas;

    public QuestAreaListener(QuestAreaManager areas) {
        this.areas = areas;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() == null) return;
        if (event.getFrom().getWorld().equals(event.getTo().getWorld())
                && event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) return;
        areas.recalculate(event.getPlayer(), true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        org.bukkit.Bukkit.getScheduler().runTask(
                org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(QuestAreaListener.class),
                () -> areas.recalculate(event.getPlayer(), true));
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        areas.recalculate(event.getPlayer(), true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        org.bukkit.Bukkit.getScheduler().runTask(
                org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(QuestAreaListener.class),
                () -> areas.recalculate(event.getPlayer(), true));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        areas.clear(event.getPlayer());
    }
}
