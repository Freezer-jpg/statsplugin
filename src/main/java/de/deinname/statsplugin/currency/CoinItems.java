package de.deinname.statsplugin.currency;

import de.deinname.statsplugin.npcshop.ConfigTemplateItemProvider;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class CoinItems {
    public enum CoinType {
        BRONZE, SILVER, GOLD
    }

    private final JavaPlugin plugin;
    private final NamespacedKey coinTypeKey;
    private final NamespacedKey currencyTypeKey;
    private final NamespacedKey currencyAmountKey;
    private final ConfigTemplateItemProvider templates;
    private final Set<String> warnedMissingTemplates = new HashSet<>();

    public CoinItems(JavaPlugin plugin) {
        this.plugin = plugin;
        this.coinTypeKey = new NamespacedKey(plugin, "coin_type");
        this.currencyTypeKey = new NamespacedKey(plugin, "currency_type");
        this.currencyAmountKey = new NamespacedKey(plugin, "currency_amount");
        this.templates = new ConfigTemplateItemProvider(plugin);
    }

    public NamespacedKey getCoinTypeKey() {
        return coinTypeKey;
    }

    public ItemStack createCoin(CoinType type, int amount) {
        if (amount <= 0) return null;
        String internalId = type.name().toLowerCase(Locale.ROOT);
        String templateId = plugin.getConfig().getString(
                "currency.coinTemplates." + internalId, internalId + "_coin");
        ItemStack base = templates.create(templateId, 1);
        boolean fallback = base == null || base.getType().isAir() || base.getType() == Material.BARRIER;

        if (fallback) {
            warnMissingTemplate(templateId, type);
            if (!plugin.getConfig().getBoolean("currency.fallbackCoinItems", true)) return null;
            base = new ItemStack(fallbackMaterial(type));
        }

        base.setAmount(Math.min(amount, base.getMaxStackSize()));
        ItemMeta meta = base.getItemMeta();
        if (meta != null) {
            if (fallback || !meta.hasDisplayName()) meta.setDisplayName(displayName(type));
            meta.getPersistentDataContainer().set(
                    coinTypeKey, PersistentDataType.STRING, type.name());
            meta.getPersistentDataContainer().set(
                    currencyTypeKey, PersistentDataType.STRING, internalId);
            meta.getPersistentDataContainer().set(
                    currencyAmountKey, PersistentDataType.INTEGER, 1);
            base.setItemMeta(meta);
        }

        debug("type=" + internalId + " amount=" + amount
                + " templateId=" + templateId
                + " fallback=" + fallback
                + " material=" + base.getType());
        return base;
    }

    public long getBronzeValue(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return 0;
        ItemMeta meta = stack.getItemMeta();
        String typeString = meta.getPersistentDataContainer().get(
                coinTypeKey, PersistentDataType.STRING);
        if (typeString == null) {
            String internalId = meta.getPersistentDataContainer().get(
                    currencyTypeKey, PersistentDataType.STRING);
            if (internalId != null) typeString = internalId.toUpperCase(Locale.ROOT);
        }
        if (typeString == null) return 0;

        CoinType type;
        try {
            type = CoinType.valueOf(typeString);
        } catch (IllegalArgumentException ex) {
            return 0;
        }

        long perItem = switch (type) {
            case BRONZE -> 1L;
            case SILVER -> 100L;
            case GOLD -> 10_000L;
        };
        return perItem * stack.getAmount();
    }

    private Material fallbackMaterial(CoinType type) {
        return switch (type) {
            case BRONZE -> Material.COPPER_INGOT;
            case SILVER -> Material.IRON_NUGGET;
            case GOLD -> Material.GOLD_NUGGET;
        };
    }

    private String displayName(CoinType type) {
        return switch (type) {
            case BRONZE -> ChatColor.GOLD + "Bronze Coin";
            case SILVER -> ChatColor.WHITE + "Silver Coin";
            case GOLD -> ChatColor.GOLD + "Gold Coin";
        };
    }

    private void warnMissingTemplate(String templateId, CoinType type) {
        if (warnedMissingTemplates.add(templateId)) {
            plugin.getLogger().warning("[CurrencyDrops] Missing coin template '" + templateId
                    + "' for " + type.name().toLowerCase(Locale.ROOT)
                    + "; using configured fallback.");
        }
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("debug.currencyDrops", false)) {
            plugin.getLogger().info("[CurrencyDrops] " + message);
        }
    }
}
