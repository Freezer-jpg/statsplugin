package de.deinname.statsplugin.loot;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.currency.CoinItems;
import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.items.ItemStatRoller;
import de.deinname.statsplugin.mobs.CustomMobManager;
import de.deinname.statsplugin.mobs.CustomMobType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public class LootListener implements Listener {
    private final JavaPlugin plugin;
    private final LootTableManager loot;
    private final CustomMobManager customMobManager;
    private final CoinItems coinItems;
    private final ItemStatKeys itemKeys;
    private final StatsManager statsManager;
    private final CurrencyManager currencyManager;

    public LootListener(JavaPlugin plugin, LootTableManager loot,
                        CustomMobManager customMobManager, CoinItems coinItems,
                        ItemStatKeys itemKeys) {
        this(plugin, loot, customMobManager, coinItems, itemKeys, null, null);
    }

    public LootListener(JavaPlugin plugin, LootTableManager loot,
                        CustomMobManager customMobManager, CoinItems coinItems,
                        ItemStatKeys itemKeys, StatsManager statsManager) {
        this(plugin, loot, customMobManager, coinItems, itemKeys, statsManager, null);
    }

    public LootListener(JavaPlugin plugin, LootTableManager loot,
                        CustomMobManager customMobManager, CoinItems coinItems,
                        ItemStatKeys itemKeys, StatsManager statsManager,
                        CurrencyManager currencyManager) {
        this.plugin = plugin;
        this.loot = loot;
        this.customMobManager = customMobManager;
        this.coinItems = coinItems;
        this.itemKeys = itemKeys;
        this.statsManager = statsManager;
        this.currencyManager = currencyManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity dead = event.getEntity();
        String tableName = null;

        if (customMobManager != null) {
            CustomMobType type = customMobManager.getType(dead);
            if (type != null) {
                String mobId = type.getId();
                dropCoinsForMob(dead, type);
                tableName = loot.getTableForCustomMobId(mobId);
                debugMobLoot("mob=" + mobId
                        + " lootTable=" + (tableName == null ? "none" : tableName)
                        + " coinDropProcessed=true");
            }
        }

        if (tableName == null) {
            tableName = loot.getTableForVanilla(dead.getType());
        }
        if (tableName == null) return;

        List<ItemStack> items = loot.generate(tableName);
        event.getDrops().clear();
        event.setDroppedExp(0);

        for (ItemStack item : items) {
            if (item == null) continue;
            double luck = 0.0;
            if (statsManager != null && dead.getKiller() instanceof Player killer) {
                var playerStats = statsManager.getStats(killer.getUniqueId());
                if (playerStats != null) luck = playerStats.getLuck();
            }
            event.getDrops().add(ItemStatRoller.rollIfNeeded(
                    plugin, item.clone(), itemKeys, luck));
        }
        debugMobLoot("lootTable=" + tableName + " itemDrops=" + items.size());
    }

    private void dropCoinsForMob(LivingEntity mob, CustomMobType type) {
        int level = Math.max(1, customMobManager.getLevel(mob));
        long bronzeDrop = switch (type) {
            case SKELETON_WARRIOR -> 10L * level;
            case SKELETON_MAGE -> 15L * level;
            case SKELETON_ASSASSIN -> 20L * level;
            case SKELETON_NECROMANCER -> 25L * level;
            case SKELETON_TANK -> 15L * level;
            case SKELETON_PALADIN -> 30L * level;
            case SKELETON_PRINCE -> 5_000L;
            default -> 5L * level;
        };
        if (bronzeDrop <= 0) return;

        debugMobLoot("mob=" + type.getId() + " level=" + level
                + " currencyBronzeValue=" + bronzeDrop);
        long gold = bronzeDrop / 10_000;
        long rest = bronzeDrop % 10_000;
        long silver = rest / 100;
        long bronze = rest % 100;
        var location = mob.getLocation();

        Player killer = mob.getKiller();
        dropCoin(location, killer, CoinItems.CoinType.GOLD, gold);
        dropCoin(location, killer, CoinItems.CoinType.SILVER, silver);
        dropCoin(location, killer, CoinItems.CoinType.BRONZE, bronze);
    }

    private void dropCoin(org.bukkit.Location location, Player killer,
                          CoinItems.CoinType type, long amount) {
        long originalAmount = amount;
        int safety = 0;
        while (amount > 0) {
            int stackAmount = (int) Math.min(64, amount);
            ItemStack item = coinItems.createCoin(type, stackAmount);
            if (item == null) {
                if (killer != null && currencyManager != null
                        && plugin.getConfig().getBoolean(
                        "currency.fallbackDirectToWallet", false)) {
                    currencyManager.addBronze(killer, originalAmount * bronzeValue(type));
                    debugMobLoot("currencyType=" + type + " amount=" + originalAmount
                            + " fallback=direct-wallet");
                }
                return;
            }
            location.getWorld().dropItemNaturally(location, item);
            amount -= item.getAmount();
            if (++safety > 1024) {
                plugin.getLogger().warning("[MobLoot] Coin stack safety limit reached for " + type);
                return;
            }
        }
    }

    private long bronzeValue(CoinItems.CoinType type) {
        return switch (type) {
            case BRONZE -> 1L;
            case SILVER -> 100L;
            case GOLD -> 10_000L;
        };
    }

    private void debugMobLoot(String message) {
        if (plugin.getConfig().getBoolean("debug.mobLoot", false)) {
            plugin.getLogger().info("[MobLoot] " + message);
        }
    }
}
