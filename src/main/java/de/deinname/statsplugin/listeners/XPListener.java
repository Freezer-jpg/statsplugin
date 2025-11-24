package de.deinname.statsplugin.listeners;

import de.deinname.statsplugin.PlayerLevel;
import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.combat.CombatParticipationTracker;
import de.deinname.statsplugin.combat.LastHitTracker;
import de.deinname.statsplugin.mobs.CustomMobManager;
import de.deinname.statsplugin.mobs.CustomMobType;
import de.deinname.statsplugin.util.ChatStacker;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Custom XP/Level system:
 * - Vanilla EXP is disabled.
 * - Only custom mobs (with our PDC) grant XP.
 * - XP is displayed using the vanilla XP bar.
 */
public class XPListener implements Listener {

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final CustomMobManager mobManager;
    private final LastHitTracker lastHitTracker;
    private final CombatParticipationTracker participation;
    private final ChatStacker chat;

    public XPListener(JavaPlugin plugin, StatsManager stats, CustomMobManager mobManager, LastHitTracker lastHitTracker, CombatParticipationTracker participation, ChatStacker chat) {
        this.plugin = plugin;
        this.stats = stats;
        this.mobManager = mobManager;
        this.lastHitTracker = lastHitTracker;
        this.participation = participation;
        this.chat = chat;
    }

    // 1) Vanilla-EXP (grüne Orbs / Player-Level) komplett ausschalten
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerExp(PlayerExpChangeEvent e) {
        // verhindert, dass der Spieler Vanilla-EXP gutgeschrieben bekommt
        e.setAmount(0);
    }

    // 2) Eigene XP-Vergabe
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();

        // Keine Vanilla-Orbs droppen lassen
        e.setDroppedExp(0);

        // Only custom mobs grant XP
        if (mobManager == null) return;
        CustomMobType t = mobManager.getType(dead);
        if (t == null) return;

        int xp = mobManager.getXp(dead);
        if (xp <= 0) return;

        // Everyone who attacked the mob OR got attacked by the mob within 10 seconds gets XP.
        var receivers = participation != null ? participation.participants(dead, 10_000L) : java.util.Collections.<java.util.UUID>emptySet();
        if (receivers.isEmpty()) {
            // Fallback: killer / last hit
            Player killer = dead.getKiller();
            if (killer == null && lastHitTracker != null) {
                killer = lastHitTracker.resolve(dead, plugin, 10_000L);
            }
            if (killer != null) receivers = java.util.Set.of(killer.getUniqueId());
        }
        if (receivers.isEmpty()) return;

        for (var uuid : receivers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            PlayerLevel lvl = stats.getLevel(p);
            lvl.addXP(xp);

            if (plugin.getConfig().getBoolean("xp.announce.chat", true)) {
                chat.send(p, "§e+" + xp + " XP");
            }
        }

        if (participation != null) participation.clear(dead);

        // Clean removal for custom mobs
        dead.setAI(false);
        dead.setInvulnerable(true);
        dead.setSilent(true);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!dead.isDead()) dead.remove();
        }, 30L);

    }
}
