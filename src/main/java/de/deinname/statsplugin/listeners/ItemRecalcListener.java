package de.deinname.statsplugin.listeners;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.items.ItemStatUtils;
import de.deinname.statsplugin.items.ItemStats;
import de.deinname.statsplugin.mana.ManaManager;
import de.deinname.statsplugin.menu.EquipmentStorage;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public class ItemRecalcListener implements Listener {

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final ManaManager mana;
    private final ItemStatKeys keys;
    private final EquipmentStorage equipment;

    public ItemRecalcListener(JavaPlugin plugin, StatsManager stats, ManaManager mana, ItemStatKeys keys, EquipmentStorage equipment) {
        this.plugin = plugin;
        this.stats = stats;
        this.mana = mana;
        this.keys = keys;
        this.equipment = equipment;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e){
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> recalc(e.getPlayer()), 1L);
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent e){
        Player p = e.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> recalc(p), 1L);
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e){
        if (!(e.getEntity() instanceof Player p)) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> recalc(p), 1L);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e){
        Player p = e.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> recalc(p), 1L);
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e){
        Player p = e.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> recalc(p), 1L);
    }

    @EventHandler
    public void onInv(InventoryClickEvent e){
        if (e.getWhoClicked() instanceof Player p){
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> recalc(p), 1L);
        }
    }


    private boolean countHandItem(ItemStack it){
        if (it == null || it.getType().isAir() || !it.hasItemMeta()) return false;
        // Armor (or wearable) should not give stats when held
        switch (it.getType()) {
            case LEATHER_HELMET, LEATHER_CHESTPLATE, LEATHER_LEGGINGS, LEATHER_BOOTS,
                 CHAINMAIL_HELMET, CHAINMAIL_CHESTPLATE, CHAINMAIL_LEGGINGS, CHAINMAIL_BOOTS,
                 IRON_HELMET, IRON_CHESTPLATE, IRON_LEGGINGS, IRON_BOOTS,
                 GOLDEN_HELMET, GOLDEN_CHESTPLATE, GOLDEN_LEGGINGS, GOLDEN_BOOTS,
                 DIAMOND_HELMET, DIAMOND_CHESTPLATE, DIAMOND_LEGGINGS, DIAMOND_BOOTS,
                 NETHERITE_HELMET, NETHERITE_CHESTPLATE, NETHERITE_LEGGINGS, NETHERITE_BOOTS,
                 TURTLE_HELMET, ELYTRA -> { return false; }
            default -> {}
        }
        var pdc = it.getItemMeta().getPersistentDataContainer();
        // Count only "combat" items in hand (weapons/shields/ability items)
        return pdc.has(keys.DAMAGE, org.bukkit.persistence.PersistentDataType.DOUBLE)
                || pdc.has(keys.ABILITY, org.bukkit.persistence.PersistentDataType.STRING)
                || pdc.has(keys.WEAPON_SCALING, org.bukkit.persistence.PersistentDataType.STRING)
                || pdc.has(keys.RANGE, org.bukkit.persistence.PersistentDataType.DOUBLE)
                || pdc.has(keys.ATTACKSPEED, org.bukkit.persistence.PersistentDataType.DOUBLE);
    }

    private void recalc(Player p){
        var ps = stats.getStats(p);
        if (ps == null) return;

        ItemStats total = ItemStats.zero();

        for (ItemStack armor : p.getInventory().getArmorContents()) {
            total = total.add(ItemStatUtils.read(armor, keys));
        }
        ItemStack main = p.getInventory().getItemInMainHand();
        if (countHandItem(main)) total = total.add(ItemStatUtils.read(main, keys));
        ItemStack off = p.getInventory().getItemInOffHand();
        if (countHandItem(off)) total = total.add(ItemStatUtils.read(off, keys));

        // NEW: add extra equipment items (rings, amulet, etc.)
        for (ItemStack it : equipment.getAll(p.getUniqueId()).values()) {
            total = total.add(ItemStatUtils.read(it, keys));
        }

        double breakingPower = ItemStatUtils.readBreakingPower(main, keys);
        double miningSpeed = ItemStatUtils.readStat(main, keys.MINING_SPEED);
        double miningLuck = ItemStatUtils.readStat(main, keys.MINING_LUCK);
        for (ItemStack item : equipment.getAll(p.getUniqueId()).values()) {
            breakingPower += ItemStatUtils.readBreakingPower(item, keys);
            miningSpeed += ItemStatUtils.readStat(item, keys.MINING_SPEED);
            miningLuck += ItemStatUtils.readStat(item, keys.MINING_LUCK);
        }
        stats.getMining(p).setItemStats(breakingPower, miningSpeed, miningLuck);

        double foragingPower = ItemStatUtils.readStat(main, keys.FORAGING_POWER);
        double foragingSpeed = ItemStatUtils.readStat(main, keys.FORAGING_SPEED);
        double foragingFortune = ItemStatUtils.readStat(main, keys.FORAGING_FORTUNE);
        for (ItemStack item : equipment.getAll(p.getUniqueId()).values()) {
            foragingPower += ItemStatUtils.readStat(item, keys.FORAGING_POWER);
            foragingSpeed += ItemStatUtils.readStat(item, keys.FORAGING_SPEED);
            foragingFortune += ItemStatUtils.readStat(item, keys.FORAGING_FORTUNE);
        }
        stats.getForaging(p).setItemStats(foragingPower, foragingSpeed, foragingFortune);
        if (plugin.getConfig().getBoolean("debug.miningStats", false)) {
            plugin.getLogger().info("[MiningStats] player=" + p.getName()
                    + " heldBreakingPower=" + ItemStatUtils.readBreakingPower(main, keys)
                    + " heldMiningSpeed=" + ItemStatUtils.readStat(main, keys.MINING_SPEED)
                    + " heldMiningLuck=" + ItemStatUtils.readStat(main, keys.MINING_LUCK)
                    + " itemBreakingPower=" + breakingPower
                    + " itemMiningSpeed=" + miningSpeed
                    + " itemMiningLuck=" + miningLuck);
        }

        ps.clearItemBonuses();

        ps.addItemDamage(total.damage());
        ps.addItemCritChance(total.critChance());
        ps.addItemCritDamage(total.critDamage());
        ps.addItemHealth(total.health());
        ps.addItemArmor(total.armor());
        ps.addItemRange(total.range());
        ps.addItemAttackSpeed(total.attackspeed());
        ps.addItemMana(total.manaMax());
        ps.addItemManaRegen(total.manaRegen());
        ps.addItemHealthRegen(total.healthRegen());
        ps.addItemSpeed(total.speed());
        ps.addItemStrength(total.strength());
        ps.addItemDexterity(total.dexterity());
        ps.addItemIntelligence(total.intelligence());
        ps.addItemWisdom(total.wisdom());
        ps.addItemBlockChance(total.blockChance());
        ps.addItemLuck(total.luck());

        stats.applyHealth(p);
        stats.applySpeed(p);

                // Apply full calculated mana (includes attributes like INT/WIS)
        mana.setMax(p, ps.getMana());
        mana.setRegen(p, ps.getManaRegen());
}
}
