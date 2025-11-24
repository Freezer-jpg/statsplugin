package de.deinname.statsplugin.skills;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.inventory.ItemStack;

public record SkillCastContext(Player player, SkillTrigger trigger, SkillInteraction interaction, ItemStack itemInHand,
                               Entity target, Location targetLocation, Event event) {
    public static SkillCastContext of(Player player, SkillTrigger trigger, SkillInteraction interaction, Event event) {
        return new SkillCastContext(player, trigger, interaction,
                player.getInventory().getItemInMainHand(), null, null, event);
    }

    public static SkillCastContext entity(Player player, SkillTrigger trigger, Entity target, Event event) {
        return new SkillCastContext(player, trigger, SkillInteraction.ENTITY,
                player.getInventory().getItemInMainHand(), target, target.getLocation(), event);
    }
}
