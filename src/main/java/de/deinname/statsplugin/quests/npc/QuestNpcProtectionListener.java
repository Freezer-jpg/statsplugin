package de.deinname.statsplugin.quests.npc;

import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class QuestNpcProtectionListener implements Listener {

    private final JavaPlugin plugin;
    private final QuestNpcManager npcs;

    public QuestNpcProtectionListener(JavaPlugin plugin, QuestNpcManager npcs) {
        this.plugin = plugin;
        this.npcs = npcs;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamageByEntity(EntityDamageByEntityEvent event) {
        protect(event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAnyDamage(EntityDamageEvent event) {
        protect(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        if (!npcs.isQuestNpc(event.getEntity())) return;
        String npcId = npcs.npcId(event.getEntity());
        plugin.getLogger().warning("[QuestNPC] Protected quest NPC died unexpectedly: "
                + event.getEntity().getUniqueId());
        if (npcId != null) {
            plugin.getServer().getScheduler().runTask(plugin, () -> npcs.respawn(npcId));
        }
    }

    private void protect(EntityDamageEvent event) {
        if (!npcs.isQuestNpc(event.getEntity())) return;
        event.setCancelled(true);
        event.setDamage(0.0);
        if (event.getEntity() instanceof LivingEntity living && !living.isDead()) {
            npcs.protect(living);
        }
        if (plugin.getConfig().getBoolean("debug.questNpcProtection", false)) {
            plugin.getLogger().info("[QuestNPC] Cancelled " + event.getCause()
                    + " damage for " + event.getEntity().getUniqueId());
        }
    }
}
