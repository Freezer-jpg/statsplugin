package de.deinname.statsplugin.skills;

import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class SkillListener implements Listener {
    private static final long DEBOUNCE_MS = 100L;
    private final JavaPlugin plugin;
    private final SkillManager skills;
    private final Map<UUID, Long> lastTrigger = new HashMap<>();

    public SkillListener(JavaPlugin plugin, SkillManager skills) {
        this.plugin = plugin;
        this.skills = skills;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || customInventoryOpen(event.getPlayer())) return;
        SkillTrigger trigger;
        SkillInteraction interaction;
        if (event.getAction() == Action.LEFT_CLICK_AIR || event.getAction() == Action.LEFT_CLICK_BLOCK) {
            trigger = SkillTrigger.LEFT_CLICK;
            interaction = event.getAction() == Action.LEFT_CLICK_AIR ? SkillInteraction.AIR : SkillInteraction.BLOCK;
        } else if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            trigger = SkillTrigger.RIGHT_CLICK;
            interaction = event.getAction() == Action.RIGHT_CLICK_AIR ? SkillInteraction.AIR : SkillInteraction.BLOCK;
        } else return;

        Player player = event.getPlayer();
        Skill skill = skills.resolveBoundSkill(player.getInventory().getItemInMainHand(), trigger, interaction);
        if (skill == null || debounced(player)) return;
        event.setCancelled(true);
        debug(player, trigger.name() + "_" + interaction.name(), skill, false);
        skills.cast(SkillCastContext.of(player, trigger, interaction, event), skill.id());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onRightClickEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || customInventoryOpen(event.getPlayer())) return;
        Player player = event.getPlayer();
        Skill skill = skills.resolveBoundSkill(player.getInventory().getItemInMainHand(),
                SkillTrigger.RIGHT_CLICK, SkillInteraction.ENTITY);
        if (skill == null || debounced(player)) return;
        event.setCancelled(true);
        debug(player, "RIGHT_CLICK_ENTITY", skill, false);
        skills.cast(SkillCastContext.entity(player, SkillTrigger.RIGHT_CLICK, event.getRightClicked(), event), skill.id());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onLeftClickEntity(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Arrow arrow
                && arrow.getScoreboardTags().contains(SkillManager.EXPLOSIVE_ARROW_TAG)) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getDamager() instanceof Player player) || customInventoryOpen(player)) return;
        var item = player.getInventory().getItemInMainHand();
        Skill replacement = skills.resolveAttackReplacement(item);
        // DamageListener applies the MMO attack-speed gate before this listener.
        // A cancelled event is not a real attack and must not consume a replacement skill.
        if (replacement != null && event.isCancelled()) return;
        if (replacement != null && skills.replacementReady(player, item, replacement)) {
            event.setCancelled(true);
            if (debounced(player)) return;
            debug(player, "REPLACE_ATTACK_ENTITY", replacement, true);
            skills.cast(SkillCastContext.entity(player, SkillTrigger.REPLACE_ATTACK, event.getEntity(), event),
                    replacement.id());
            return;
        }
        Skill skill = skills.resolveBoundSkill(item, SkillTrigger.LEFT_CLICK, SkillInteraction.ENTITY);
        boolean cancelBowMelee = skills.shouldPreventBowMelee(item);
        if (skill == null && !cancelBowMelee) return;
        event.setCancelled(true);
        if (skill == null || debounced(player)) return;
        debug(player, "LEFT_CLICK_ENTITY", skill, true);
        skills.cast(SkillCastContext.entity(player, SkillTrigger.LEFT_CLICK, event.getEntity(), event), skill.id());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBowShot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        var item = player.getInventory().getItemInMainHand();
        Skill replacement = skills.resolveAttackReplacement(item);
        if (replacement != null && skills.replacementReady(player, item, replacement)) {
            event.setCancelled(true);
            if (debounced(player)) return;
            debug(player, "REPLACE_ATTACK_BOW", replacement, true);
            skills.cast(new SkillCastContext(player, SkillTrigger.REPLACE_ATTACK, SkillInteraction.BOW_SHOT,
                    item, null, null, null), replacement.id());
            return;
        }
        Skill skill = skills.resolveBoundSkill(player.getInventory().getItemInMainHand(),
                SkillTrigger.BOW_SHOT, SkillInteraction.BOW_SHOT);
        if (skill == null || debounced(player)) return;
        debug(player, "BOW_SHOT", skill, false);
        skills.cast(SkillCastContext.of(player, SkillTrigger.BOW_SHOT, SkillInteraction.BOW_SHOT, event), skill.id());
    }

    @EventHandler(ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (event.getEntity() instanceof Arrow arrow) skills.explodeArrow(arrow);
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        plugin.getServer().getScheduler().runTask(plugin, () -> skills.applyPassives(event.getPlayer()));
    }
    @EventHandler public void onHeld(PlayerItemHeldEvent event) {
        plugin.getServer().getScheduler().runTask(plugin, () -> skills.applyPassives(event.getPlayer()));
    }
    @EventHandler public void onInventory(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            plugin.getServer().getScheduler().runTask(plugin, () -> skills.applyPassives(player));
        }
    }

    private boolean debounced(Player player) {
        long now = System.currentTimeMillis();
        long last = lastTrigger.getOrDefault(player.getUniqueId(), 0L);
        if (now - last < DEBOUNCE_MS) return true;
        lastTrigger.put(player.getUniqueId(), now);
        return false;
    }

    private boolean customInventoryOpen(Player player) {
        return player.getOpenInventory().getTopInventory().getType() != InventoryType.CRAFTING;
    }

    private void debug(Player player, String trigger, Skill skill, boolean cancelVanilla) {
        skills.debugTrigger("player=" + player.getName() + " trigger=" + trigger
                + " item=" + player.getInventory().getItemInMainHand().getType()
                + " skill=" + skill.id() + " cancelVanillaDamage=" + cancelVanilla);
    }
}
