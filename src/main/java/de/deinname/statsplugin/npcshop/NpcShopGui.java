package de.deinname.statsplugin.npcshop;

import de.deinname.statsplugin.currency.CurrencyManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class NpcShopGui {

    public static final String TITLE_PREFIX = "§8Shop: ";

    private final JavaPlugin plugin;
    private final NpcShopRepository repo;
    private final CurrencyManager currency;
    private final TemplateItemProvider templates;
    private final NpcBuybackGui buybackGui;
    private final NpcBuybackRepository buybackRepo;

    private final org.bukkit.NamespacedKey KEY_SHOP;
    private final org.bukkit.NamespacedKey KEY_OFFER;
    private de.deinname.statsplugin.quests.integration.QuestIntegrationService quests;

    public NpcShopGui(JavaPlugin plugin,
                      NpcShopRepository repo,
                      CurrencyManager currency,
                      TemplateItemProvider templates,
                      NpcBuybackRepository buybackRepo,
                      NpcBuybackGui buybackGui) {
        this.plugin = plugin;
        this.repo = repo;
        this.currency = currency;
        this.templates = templates;
        this.buybackRepo = buybackRepo;
        this.buybackGui = buybackGui;
        this.KEY_SHOP = new org.bukkit.NamespacedKey(plugin, "npcshop_shop");
        this.KEY_OFFER = new org.bukkit.NamespacedKey(plugin, "npcshop_offer");
    }

    public boolean isShopTitle(String title) {
        return title != null && title.startsWith(TITLE_PREFIX);
    }

    public void setQuestIntegration(de.deinname.statsplugin.quests.integration.QuestIntegrationService quests) {
        this.quests = quests;
    }

    public void open(Player p, NpcShopRepository.Shop shop) {
        Inventory inv = Bukkit.createInventory(p, 54, TITLE_PREFIX + "§f" + shop.name());

        int slot = 0;
        for (int i = 0; i < shop.offers().size() && slot < 45; i++) {
            var offer = shop.offers().get(i);

            ItemStack icon;
            if (offer.templateId() != null) {
                icon = templates.create(offer.templateId(), offer.amount());
                if (icon == null) icon = new ItemStack(Material.BARRIER);
            } else {
                icon = new ItemStack(offer.material(), offer.amount());
            }

            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                String mode = offer.mode() == NpcShopRepository.Mode.BUY ? "§aBUY" : "§cSELL";
                String name = displayNameForOffer(icon, offer);
                meta.setDisplayName(mode + " §f" + name + " §7x" + offer.amount());

                List<String> lore = new ArrayList<>();
                lore.add("§7Price: " + formatBronze(offer.priceBronze()));
                lore.add(" ");
                lore.add(offer.mode() == NpcShopRepository.Mode.BUY ? "§eClick to purchase" : "§eClick to sell");

                meta.setLore(lore);
                meta.getPersistentDataContainer().set(KEY_SHOP, PersistentDataType.STRING, shop.id());
                meta.getPersistentDataContainer().set(KEY_OFFER, PersistentDataType.INTEGER, i);
                icon.setItemMeta(meta);
            }

            inv.setItem(slot++, icon);
        }

        inv.setItem(49, button(Material.BARRIER, "§cClose", List.of("§7Close this shop")));
        inv.setItem(50, button(Material.CHEST, "§eBuyback (last hour)", List.of("§7Buy back items you sold recently")));

        for (int i = 45; i < 54; i++) {
            if (inv.getItem(i) == null) inv.setItem(i, filler());
        }

        p.openInventory(inv);
        if (quests != null) quests.shopOpened(p, shop.id());
    }

    public void handleClick(Player p, ItemStack clicked) {
        if (clicked == null || clicked.getType() == Material.AIR) return;

        ItemMeta meta = clicked.getItemMeta();
        if (meta == null) return;

        if (clicked.getType() == Material.BARRIER) {
            p.closeInventory();
            return;
        }

        if (clicked.getType() == Material.CHEST && meta.hasDisplayName() && meta.getDisplayName().contains("Buyback")) {
            buybackGui.open(p);
            return;
        }

        var pdc = meta.getPersistentDataContainer();
        String shopId = pdc.get(KEY_SHOP, PersistentDataType.STRING);
        Integer idx = pdc.get(KEY_OFFER, PersistentDataType.INTEGER);
        if (shopId == null || idx == null) return;

        NpcShopRepository.Shop shop = repo.getShop(shopId);
        if (shop == null || idx < 0 || idx >= shop.offers().size()) {
            p.sendMessage("§cThis shop is not available.");
            return;
        }

        var offer = shop.offers().get(idx);
        if (offer.priceBronze() <= 0) {
            p.sendMessage("§cThis offer is not configured correctly.");
            return;
        }

        if (offer.mode() == NpcShopRepository.Mode.BUY) {
            if (!currency.removeBronze(p, offer.priceBronze())) {
                p.sendMessage("§cYou do not have enough coins.");
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                return;
            }

            ItemStack give;
            if (offer.templateId() != null) {
                give = templates.create(offer.templateId(), offer.amount());
                if (give == null) {
                    currency.addBronze(p, offer.priceBronze());
                    p.sendMessage("§cThis template is missing.");
                    return;
                }
            } else {
                give = new ItemStack(offer.material(), offer.amount());
            }

            var left = p.getInventory().addItem(give);
            if (!left.isEmpty()) {
                // refund
                currency.addBronze(p, offer.priceBronze());
                p.sendMessage("§cNot enough inventory space.");
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                return;
            }

            p.sendMessage("§aPurchased for " + formatBronze(offer.priceBronze()) + "§a.");
            p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1f, 1.2f);
            if (quests != null) {
                quests.shopTransaction(p, shop.id(), offer.templateId(), offer.material(), offer.amount(), true);
            }
            return;
        }

        // SELL
        ItemStack soldStack = null;

        if (offer.templateId() != null) {
            soldStack = removeTemplateItems(p.getInventory(), offer.templateId(), offer.amount());
        } else {
            soldStack = removeMaterialItems(p.getInventory(), offer.material(), offer.amount());
        }

        if (soldStack == null) {
            p.sendMessage("§cYou do not have enough items to sell.");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }

        currency.addBronze(p, offer.priceBronze());

        // store buyback: store exact stack sold (with meta)
        buybackRepo.add(p.getUniqueId(), soldStack.clone(), offer.priceBronze());
        if (quests != null) {
            quests.shopTransaction(p, shop.id(), offer.templateId(), offer.material(), offer.amount(), false);
        }

        p.sendMessage("§aSold for " + formatBronze(offer.priceBronze()) + "§a.");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
    }

    private ItemStack removeTemplateItems(PlayerInventory inv, String templateId, int amount) {
        int left = amount;
        ItemStack removed = null;

        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType() == Material.AIR) continue;
            if (!templates.matches(it, templateId)) continue;

            int take = Math.min(left, it.getAmount());
            if (removed == null) {
                removed = it.clone();
                removed.setAmount(take);
            } else {
                removed.setAmount(removed.getAmount() + take);
            }

            it.setAmount(it.getAmount() - take);
            if (it.getAmount() <= 0) inv.setItem(i, null);

            left -= take;
            if (left <= 0) break;
        }

        return left <= 0 ? removed : null;
    }

    private static ItemStack removeMaterialItems(PlayerInventory inv, Material mat, int amount) {
        int left = amount;
        ItemStack removed = null;

        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType() != mat) continue;

            int take = Math.min(left, it.getAmount());
            if (removed == null) {
                removed = it.clone();
                removed.setAmount(take);
            } else {
                removed.setAmount(removed.getAmount() + take);
            }

            it.setAmount(it.getAmount() - take);
            if (it.getAmount() <= 0) inv.setItem(i, null);

            left -= take;
            if (left <= 0) break;
        }

        return left <= 0 ? removed : null;
    }

    private static ItemStack button(Material mat, String name, List<String> lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        it.setItemMeta(meta);
        return it;
    }

    private static ItemStack filler() {
        ItemStack it = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(" ");
        it.setItemMeta(meta);
        return it;
    }

    private String formatBronze(long bronze) {
        return currency.formatter().legacy(bronze);
    }

    private static String displayNameForOffer(ItemStack icon, NpcShopRepository.Offer offer) {
        try {
            ItemMeta meta = icon.getItemMeta();
            if (meta != null && meta.hasDisplayName()) {
                String dn = meta.getDisplayName();
                if (dn != null && !dn.isBlank()) return stripColor(dn);
            }
        } catch (Exception ignored) {}

        if (offer.templateId() != null) return offer.templateId();
        return prettyMat(offer.material());
    }

    private static String prettyMat(Material m) {
        String s = m.name().toLowerCase(Locale.ROOT).replace("_", " ");
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String stripColor(String s) {
        return s.replaceAll("§.", "");
    }
}
