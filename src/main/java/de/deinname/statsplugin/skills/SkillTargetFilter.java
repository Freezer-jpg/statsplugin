package de.deinname.statsplugin.skills;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class SkillTargetFilter {
    private final NamespacedKey questNpc;
    private final NamespacedKey questObject;

    public SkillTargetFilter(JavaPlugin plugin) {
        questNpc = new NamespacedKey(plugin, "quest_npc_id");
        questObject = new NamespacedKey(plugin, "quest_object_id");
    }

    public boolean isValidTarget(Player caster, Entity entity) {
        if (!(entity instanceof LivingEntity living) || entity == caster || !entity.isValid() || entity.isDead()) return false;
        if (entity instanceof Player || entity instanceof ArmorStand || entity instanceof Display) return false;
        if (!caster.canSee(entity) || living.isInvisible()) return false;
        if (has(entity, questNpc) || has(entity, questObject)) return false;
        return true;
    }

    private boolean has(Entity entity, NamespacedKey key) {
        String value = entity.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return value != null && !value.isBlank();
    }
}
