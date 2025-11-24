package de.deinname.statsplugin.combat;

import de.deinname.statsplugin.mobs.CustomMobManager;
import de.deinname.statsplugin.mobs.CustomMobType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;

public class GlobalTargetListener implements Listener {

    private final CustomMobManager mobManager;

    public GlobalTargetListener(CustomMobManager mobManager) {
        this.mobManager = mobManager;
    }

    @EventHandler
    public void onEntityTarget(EntityTargetLivingEntityEvent e) {
        Entity entity = e.getEntity();
        if (!(entity instanceof LivingEntity attacker)) return;
        if (!(e.getTarget() instanceof LivingEntity target)) return;

        CustomMobType type = mobManager.getType(attacker);
        if (type == CustomMobType.SKELETON_MAGE) {
            e.setCancelled(true);
            e.setTarget(null);
        }

        CustomMobType aType = mobManager.getType(attacker);
        CustomMobType tType = mobManager.getType(target);

        // wenn beides unsere Custom-Mobs sind → kein Target
        if (aType != null && tType != null) {
            e.setCancelled(true);
            e.setTarget(null);
        }
    }

}
