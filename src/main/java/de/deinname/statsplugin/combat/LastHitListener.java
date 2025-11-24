package de.deinname.statsplugin.combat;

import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class LastHitListener implements Listener {

    private final JavaPlugin plugin;
    private final LastHitTracker tracker;
    private final CombatParticipationTracker participation;

    public LastHitListener(JavaPlugin plugin, LastHitTracker tracker, CombatParticipationTracker participation) {
        this.plugin = plugin;
        this.tracker = tracker;
        this.participation = participation;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Player p = null;

        if (e.getDamager() instanceof Player pl) p = pl;

        // projectiles
        if (p == null && e.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player pl) {
            p = pl;
        }

        // if your mage beam uses a custom entity/projectile, it often ends up here as Projectile anyway.
        if (p != null) {
            tracker.mark(e.getEntity(), p);

            // Player attacked a mob
            if (!(e.getEntity() instanceof Player)) {
                participation.mark(e.getEntity(), p);
            }
        }

        // Mob attacked player
        if (e.getEntity() instanceof Player victim) {
            Entity damager = e.getDamager();
            if (damager instanceof Projectile proj && proj.getShooter() instanceof Entity shooter && !(shooter instanceof Player)) {
                participation.mark(shooter, victim);
            } else if (!(damager instanceof Player)) {
                participation.mark(damager, victim);
            }
        }
    }
}
