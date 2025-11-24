package de.deinname.statsplugin.currency;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public class CoinPickupListener implements Listener {

    private final JavaPlugin plugin;
    private final CurrencyManager currencyManager;
    private final CoinItems coinItems;

    public CoinPickupListener(JavaPlugin plugin, CurrencyManager currencyManager, CoinItems coinItems) {
        this.plugin = plugin;
        this.currencyManager = currencyManager;
        this.coinItems = coinItems;
    }


    /**
     * Wird auch gefeuert, wenn das Inventar voll ist.
     * Wir verhindern den normalen Pickup und wandeln die Coins direkt in Währung um.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttemptPickup(PlayerAttemptPickupItemEvent e) {
        Entity entity = e.getPlayer();
        if (!(entity instanceof Player player)) return;

        ItemStack stack = e.getItem().getItemStack();
        if (stack == null) return;

        // Wert in Bronze ausrechnen (inkl. Menge im Stack)
        long bronzeValue = coinItems.getBronzeValue(stack);
        if (bronzeValue <= 0) {
            return; // kein Coin-Item
        }

        // Coin-Type für Sounds ermitteln
        CoinItems.CoinType type = getCoinType(stack);

        // Pickup verhindern & Item entfernen (niemals ins Inventar legen)
        e.setCancelled(true);
        e.getItem().remove();

        // Coins gutschreiben
        currencyManager.addBronze(player, bronzeValue);
        if (plugin.getConfig().getBoolean("debug.currencyDrops", false)) {
            plugin.getLogger().info("[CurrencyDrops] pickup player=" + player.getName()
                    + " type=" + (type == null ? "unknown" : type.name().toLowerCase())
                    + " stackAmount=" + stack.getAmount()
                    + " bronzeValue=" + bronzeValue
                    + " converted=true");
        }

        // Sounds abspielen: bis zu 5x, abhängig von der Anzahl im Stack
        int stackAmount = Math.max(1, stack.getAmount());
        int times = Math.min(stackAmount, 5);
        playCoinSounds(player, type, times);

        // Optional: kleine Actionbar-Message (wie vorher)
        //long[] gsb = CurrencyManager.fromBronze(bronzeValue);
        //player.sendActionBar("§6+ " + gsb[0] + "g §7" + gsb[1] + "s §c" + gsb[2] + "b");
    }

    /**
     * Liest den CoinType aus dem PDC, falls vorhanden.
     */
    private CoinItems.CoinType getCoinType(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        ItemMeta meta = stack.getItemMeta();
        String typeStr = meta.getPersistentDataContainer().get(
                coinItems.getCoinTypeKey(),
                PersistentDataType.STRING
        );
        if (typeStr == null) return null;

        try {
            return CoinItems.CoinType.valueOf(typeStr);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * Spielt je nach CoinType andere Sounds.
     * Wird 'times' mal hintereinander aufgerufen (Cap 5).
     */
    private void playCoinSounds(Player player, CoinItems.CoinType type, int times) {

        if (type == null) type = CoinItems.CoinType.BRONZE;

        Sound sound;
        float basePitch;

        switch (type) {
            case BRONZE -> {
                sound = Sound.BLOCK_AMETHYST_BLOCK_HIT;
                basePitch = 1.4f;
            }
            case SILVER -> {
                sound = Sound.BLOCK_AMETHYST_BLOCK_HIT;
                basePitch = 1.6f;
            }
            case GOLD -> {
                sound = Sound.BLOCK_AMETHYST_BLOCK_HIT;
                basePitch = 1.0f;
            }
            default -> {
                sound = Sound.BLOCK_AMETHYST_BLOCK_HIT;
                basePitch = 1.4f;
            }
        }

        // Delay zwischen einzelnen Sounds (in Ticks)
        int delayPerPing = 2; // 2 Ticks = 0.1s

        for (int i = 0; i < times; i++) {
            final int index = i;

            Bukkit.getScheduler().runTaskLater(
                    plugin,                        // dein Plugin
                    () -> player.playSound(
                            player.getLocation(),
                            sound,
                            1.0f,
                            basePitch + (index * 0.05f) // leichter pitch-Anstieg (nice Effekt)
                    ),
                    index * delayPerPing
            );
        }
    }

}
