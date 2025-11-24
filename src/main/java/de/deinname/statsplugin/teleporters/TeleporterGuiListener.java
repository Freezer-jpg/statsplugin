package de.deinname.statsplugin.teleporters;

import de.deinname.statsplugin.combat.CombatTagService;
import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.quests.integration.QuestIntegrationService;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

public final class TeleporterGuiListener implements Listener {
    private final TeleporterGui gui;
    private final TeleporterManager teleporters;
    private final TeleporterProgressStorage progress;
    private final CurrencyManager currency;
    private final CombatTagService combat;
    private final QuestIntegrationService quests;
    private final TeleporterAccessService access;

    public TeleporterGuiListener(TeleporterGui gui, TeleporterManager teleporters,
                                 TeleporterProgressStorage progress, CurrencyManager currency,
                                 CombatTagService combat, QuestIntegrationService quests,
                                 TeleporterAccessService access) {
        this.gui = gui;
        this.teleporters = teleporters;
        this.progress = progress;
        this.currency = currency;
        this.combat = combat;
        this.quests = quests;
        this.access = access;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof TeleporterHolder)) return;

        event.setCancelled(true);
        int raw = event.getRawSlot();
        if (raw < 0 || raw >= top.getSize()) return;
        if (raw == 49) {
            gui.back(player);
            return;
        }

        ItemStack item = event.getCurrentItem();
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        var pdc = meta.getPersistentDataContainer();

        if (pdc.has(gui.keyPage(), PersistentDataType.INTEGER)
                && !pdc.has(gui.keyId(), PersistentDataType.STRING)) {
            Integer targetPage = pdc.get(gui.keyPage(), PersistentDataType.INTEGER);
            if (targetPage != null) gui.open(player, targetPage);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
            return;
        }

        String id = pdc.get(gui.keyId(), PersistentDataType.STRING);
        if (id == null || id.isBlank()) return;
        Integer storedPage = pdc.get(gui.keyPage(), PersistentDataType.INTEGER);
        int page = storedPage == null ? 0 : storedPage;

        if (!progress.isUnlocked(player, id)) {
            player.sendMessage("§cThis teleporter is locked.");
            reject(player, page);
            return;
        }

        TeleporterPoint point = teleporters.getById(id).orElse(null);
        if (point == null) {
            player.sendMessage("§cTeleporter not found.");
            gui.open(player, page);
            return;
        }
        if (access != null && !access.canUse(player, point)) {
            player.sendMessage("§cThis teleporter is disabled or locked.");
            reject(player, page);
            return;
        }
        if (combat != null && combat.isInCombat(player)) {
            int left = Math.max(1, combat.secondsLeft(player));
            player.sendMessage("§cYou can't teleport while in combat. Wait §e" + left + "§c seconds.");
            reject(player, page);
            return;
        }

        long cost = point.costBronze();
        long balanceBefore = currency.getBronze(player);
        if (gui.plugin().getConfig().getBoolean("debug.teleporters", false)) {
            gui.plugin().getLogger().info("[Teleporters] charge id=" + point.id()
                    + " costBronze=" + cost + " player=" + player.getName()
                    + " balanceBefore=" + balanceBefore);
        }
        if (!currency.removeBronze(player, cost)) {
            player.sendMessage("§cNot enough currency. Cost: " + currency.formatter().legacy(cost));
            reject(player, page);
            return;
        }

        Location destination = point.destination();
        if (destination == null) {
            currency.addBronze(player, cost);
            player.sendMessage("§cWorld not loaded for teleporter: §e" + point.name());
            gui.open(player, page);
            return;
        }

        player.closeInventory();
        boolean teleported = player.teleport(destination);
        if (!teleported) {
            currency.addBronze(player, cost);
            player.sendMessage("§cTeleport failed. Your cost was refunded.");
            return;
        }
        if (quests != null) quests.teleporterUsed(player, point.id());
        if (gui.plugin().getConfig().getBoolean("debug.teleporters", false)) {
            gui.plugin().getLogger().info("[Teleporters] charged id=" + point.id()
                    + " costBronze=" + cost + " player=" + player.getName()
                    + " balanceAfter=" + currency.getBronze(player));
        }
        player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
        player.sendMessage("§aTeleported to §e" + point.name() + "§a (-"
                + currency.formatter().legacy(cost) + "§a)");
    }

    private void reject(Player player, int page) {
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
        gui.open(player, page);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof TeleporterHolder)) return;
        for (int raw : event.getRawSlots()) {
            if (raw < top.getSize()) {
                event.setCancelled(true);
                return;
            }
        }
    }
}
