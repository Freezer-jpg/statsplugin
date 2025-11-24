package de.deinname.statsplugin.combat;

import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Updates CombatTagService when players deal or receive damage.
 */
public final class CombatTagListener implements Listener {

    private final CombatTagService combat;

    public CombatTagListener(CombatTagService combat) {
        this.combat = combat;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        // Victim
        if (e.getEntity() instanceof Player victim) {
            combat.tag(victim);
        }

        // Damager
        if (e.getDamager() instanceof Player p) {
            combat.tag(p);
            return;
        }

        if (e.getDamager() instanceof Projectile proj) {
            Object shooter = proj.getShooter();
            if (shooter instanceof Player p) {
                combat.tag(p);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        combat.clear(e.getPlayer());
    }
}
