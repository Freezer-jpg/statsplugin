package de.deinname.statsplugin.menu;

import de.deinname.statsplugin.backpack.gui.BackpackListener;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import de.deinname.statsplugin.quests.gui.QuestsGui;
import de.deinname.statsplugin.backpack.BackpackRules;
import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.items.ItemStatUtils;
import de.deinname.statsplugin.util.ChatStacker;
import de.deinname.statsplugin.backpack.BackpackService;
import de.deinname.statsplugin.teleporters.TeleporterGui;

import static de.deinname.statsplugin.menu.MenuItemService.MENU_SLOT;

public final class MenuListener implements Listener {

    private final MenuItemService menuItem;
    private final StatsMenuGui mainGui;
    private final EquipmentGui equipGui;
    private final EquipmentStorage storage;
    private final ModelIdResolver modelId;
    private final QuestsGui questsGui;
    private final BackpackService backpackService;
    private final BackpackRules backpackRules;
    private final de.deinname.statsplugin.backpack.gui.BackpackListener backpackListener;
    private final AttributeMenuGui attributeGui;
    private final ProfileMenuGui profileGui;
    private final TeleporterGui teleporterGui;
    private final StatsManager stats;
    private final ItemStatKeys itemKeys;
    private final ChatStacker chat;

    public MenuListener(MenuItemService menuItem, StatsMenuGui mainGui, EquipmentGui equipGui,
                        QuestsGui questsGui, BackpackListener backpackListener,
                        BackpackService backpackService,
                        BackpackRules backpackRules,
                        EquipmentStorage storage, ModelIdResolver modelId,
                        AttributeMenuGui attributeGui,
                        ProfileMenuGui profileGui,
                        TeleporterGui teleporterGui,
                        StatsManager stats, ItemStatKeys itemKeys, ChatStacker chat)
    {
        this.menuItem = menuItem;
        this.mainGui = mainGui;
        this.equipGui = equipGui;
        this.questsGui = questsGui;
        this.storage = storage;
        this.modelId = modelId;
        this.backpackListener = backpackListener;
        this.backpackService = backpackService;
        this.backpackRules = backpackRules;
        this.attributeGui = attributeGui;
        this.profileGui = profileGui;
        this.teleporterGui = teleporterGui;
        this.stats = stats;
        this.itemKeys = itemKeys;
        this.chat = chat;
    }

    // open with left/right click in hand
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK &&
                a != Action.LEFT_CLICK_AIR && a != Action.LEFT_CLICK_BLOCK) return;

        if (!menuItem.isMenuItem(e.getItem())) return;

        e.setCancelled(true);
        mainGui.open(e.getPlayer());
    }

    // lock dropping the menu item
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent e) {
        if (menuItem.isMenuItem(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;

        Inventory top = e.getView().getTopInventory();
        boolean isMain = top.getHolder() instanceof MenuHolder;
        boolean isProfile = top.getHolder() instanceof ProfileMenuHolder;
        boolean isEquip = top.getHolder() instanceof EquipmentHolder;

        ItemStack current = e.getCurrentItem();
        ItemStack cursor = e.getCursor();

        // 1) Menu item is never movable + clicking it in inventory opens menu
        if (menuItem.isMenuItem(current) || menuItem.isMenuItem(cursor)) {
            e.setCancelled(true);
            if (menuItem.isMenuItem(current)) mainGui.open(p);
            return;
        }

        // 2) Block number-key swapping with slot 8
        if (e.getClick() == ClickType.NUMBER_KEY) {
            if (e.getHotbarButton() == MENU_SLOT) {
                e.setCancelled(true);
                return;
            }
        }

        // 3) Main menu: fully locked, only handle button clicks
        if (isMain && e.getRawSlot() < top.getSize()) {
            e.setCancelled(true);

            int slot = e.getRawSlot();
            if (slot == 12) { equipGui.open(p); return; }
            if (slot == 16) { if (questsGui != null && mainGui.isQuestsAvailable()) questsGui.open(p); else p.sendMessage("§cCurrently unavailable"); return; }
            if (slot == 14) { if (backpackListener != null) backpackListener.openMenu(p); else p.sendMessage("§cCurrently unavailable"); return; }
            if (slot == 10) { profileGui.openProfile(p); return; }
            if (slot == 20) { teleporterGui.open(p); return; }
            if (slot == 24) { if (mainGui.isSkillsAvailable()) profileGui.openSkills(p); else p.sendMessage("§cCurrently unavailable"); return; }
            return;
        }

        if (isProfile && e.getRawSlot() < top.getSize()) {
            e.setCancelled(true);
            ProfileMenuHolder holder = (ProfileMenuHolder) top.getHolder();
            int slot = e.getRawSlot();
            if (slot == 22) {
                if (holder.view() == ProfileMenuHolder.View.PROFILE
                        || holder.view() == ProfileMenuHolder.View.SKILLS) {
                    mainGui.open(p);
                } else {
                    profileGui.openSkills(p);
                }
                return;
            }
            if (holder.view() == ProfileMenuHolder.View.PROFILE) {
                if (slot == 14) attributeGui.open(p);
                else if (slot == 16) profileGui.openSkills(p);
            } else if (holder.view() == ProfileMenuHolder.View.SKILLS) {
                if (slot == 11) {
                    if (profileGui.isMiningAvailable()) profileGui.openMining(p);
                    else p.sendMessage("§cCurrently unavailable");
                } else if (slot == 15) {
                    if (profileGui.isForagingAvailable()) profileGui.openForaging(p);
                    else p.sendMessage("§cCurrently unavailable");
                }
            }
            return;
        }


        // 4) Equipment GUI behavior
        if (isEquip) {
            e.setCancelled(true);

            // prevent shift stuff
            if (e.isShiftClick()) return;
            if (e.getClick() == ClickType.NUMBER_KEY) return;

            int raw = e.getRawSlot();
            int topSize = top.getSize();

            // Back button
            if (raw == 49 && raw < topSize) {
                mainGui.open(p);
                return;
            }

            // Clicked item in player inventory while equipment GUI open = try equip it
            if (raw >= topSize) {
                if (current == null || current.getType().isAir()) return;
                tryEquipAuto(p, current);
                equipGui.open(p);
                return;
            }

            // Only equipment slots are interactive
            if (!EquipmentLayout.SLOTS.containsKey(raw)) return;

            // Cursor has item => place/equip into this slot
            if (cursor != null && !cursor.getType().isAir()) {
                if (!canPlaceIntoSlot(cursor, raw)) return;
                if (!swapIntoSlot(p, raw, cursor)) return; // if no inv space for swap-back, cancel
                equipGui.open(p);
                storage.save(); // <— Equipment sofort persistieren
                return;
            }

            // Cursor empty => remove item from slot if possible
            if (cursor == null || cursor.getType().isAir()) {
                if (!removeFromSlot(p, raw)) return; // if no inv space -> do nothing
                equipGui.open(p);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        boolean isMain = top.getHolder() instanceof MenuHolder;
        boolean isProfile = top.getHolder() instanceof ProfileMenuHolder;
        boolean isEquip = top.getHolder() instanceof EquipmentHolder;
        if (!isMain && !isEquip && !isProfile) return;

        // block any drag into top inventory
        int topSize = top.getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < topSize) {
                e.setCancelled(true);
                return;
            }
        }
    }

    // ---------- Equip logic ----------

    // auto equip (based on model id)
    private void tryEquipAuto(Player p, ItemStack item) {
        if (item == null || item.getType().isAir()) return;

        // Block equipping if under required level
        if (isUnderLevelForEquip(p, item)) return;

        // vanilla armor
        if (isArmor(item)) {
            int slot = armorSlotFor(item);
            if (slot == -1) return;
            if (!swapIntoSlot(p, slot, item)) return;
            return;
        }

        int id = modelId.getModelId(item);
        int target = switch (id) {
            case 4001 -> 31; // gloves
            case 4002 -> chooseFree(p, 13, 14); // rings
            case 4003 -> 22; // amulet
            case 4004 -> 32; // belt
            case 4005 -> 33; // backpack
            case 4006 -> 24; // glider
            case 4007 -> chooseFree(p, 40, 41, 42, 43); // talisman
            default -> -1;
        };
        if (target == -1) return;
        swapIntoSlot(p, target, item);
        storage.save(); // <— Equipment sofort persistieren
    }

    private int chooseFree(Player p, int... slots) {
        for (int s : slots) if (storage.get(p.getUniqueId(), s) == null) return s;
        return slots[0];
    }

    private boolean canPlaceIntoSlot(ItemStack item, int guiSlot) {
        // armor slots accept only matching armor pieces
        if (guiSlot == 10 || guiSlot == 19 || guiSlot == 28 || guiSlot == 37) {
            return armorSlotFor(item) == guiSlot;
        }

        int id = modelId.getModelId(item);
        return switch (guiSlot) {
            case 31 -> id == 4001;
            case 13, 14 -> id == 4002;
            case 22 -> id == 4003;
            case 32 -> id == 4004;
            case 33 -> id == 4005 || id == 4015 || id == 4025;
            case 24 -> id == 4006;
            case 40, 41, 42, 43 -> id == 4007;
            default -> false;
        };
    }

    // Swaps item into slot (armor or extra). If slot had old item, we only swap if inventory has space.
    private boolean swapIntoSlot(Player p, int guiSlot, ItemStack newItem) {
        ItemStack old = getFromSlot(p, guiSlot);

        // Level requirement check for any equipment slot (armor + custom slots)
        if (isUnderLevelForEquip(p, newItem)) {
            return false;
        }

        // Backpack rule: swapping to smaller only if disappearing pages are empty
        if (guiSlot == 33 && old != null && !old.getType().isAir()) {
            if (!backpackRules.canSwap(old, newItem)) {
                p.sendMessage("§cYou can't equip a smaller backpack while the extra pages contain items.");
                return false;
            }
        }

        // If old exists and no space -> cancel
        if (old != null && !old.getType().isAir() && p.getInventory().firstEmpty() == -1) {
            return false;
        }

        // Remove one from player inventory (must happen BEFORE we modify meta)
        if (!removeOneMatching(p, newItem)) return false;

        // Put new item
        ItemStack equipStack = newItem.clone();

        // If equipping a backpack: ensure it has a persistent id (on equipped copy)
        if (guiSlot == 33 && backpackService.isBackpack(equipStack)) {
            backpackService.getOrCreateId(equipStack);
        }

        setToSlot(p, guiSlot, equipStack);

        if (old != null && !old.getType().isAir()) {
            p.getInventory().addItem(old);
        }

        storage.save();
        return true;
    }


    // Removes item from slot only if inventory has space
    private boolean removeFromSlot(Player p, int guiSlot) {
        ItemStack old = getFromSlot(p, guiSlot);
        if (old == null || old.getType().isAir()) return false;

        // Backpack rule: only unequip if completely empty
        if (guiSlot == 33) {
            if (!backpackRules.canUnequip(old)) {
                p.sendMessage("§cYou can only unequip your backpack if it is completely empty.");
                return false;
            }
        }

        if (p.getInventory().firstEmpty() == -1) {
            return false;
        }

        clearSlot(p, guiSlot);
        p.getInventory().addItem(old);
        storage.save();
        return true;
    }

    private ItemStack getFromSlot(Player p, int guiSlot) {
        if (guiSlot == 10) return p.getInventory().getHelmet();
        if (guiSlot == 19) return p.getInventory().getChestplate();
        if (guiSlot == 28) return p.getInventory().getLeggings();
        if (guiSlot == 37) return p.getInventory().getBoots();
        return storage.get(p.getUniqueId(), guiSlot);
    }

    private void setToSlot(Player p, int guiSlot, ItemStack it) {
        if (guiSlot == 10) { p.getInventory().setHelmet(it); return; }
        if (guiSlot == 19) { p.getInventory().setChestplate(it); return; }
        if (guiSlot == 28) { p.getInventory().setLeggings(it); return; }
        if (guiSlot == 37) { p.getInventory().setBoots(it); return; }
        storage.set(p.getUniqueId(), guiSlot, it);
    }

    private void clearSlot(Player p, int guiSlot) {
        if (guiSlot == 10) { p.getInventory().setHelmet(null); return; }
        if (guiSlot == 19) { p.getInventory().setChestplate(null); return; }
        if (guiSlot == 28) { p.getInventory().setLeggings(null); return; }
        if (guiSlot == 37) { p.getInventory().setBoots(null); return; }
        storage.clear(p.getUniqueId(), guiSlot);
    }

    private boolean removeOneMatching(Player p, ItemStack item) {
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            ItemStack it = p.getInventory().getItem(i);
            if (it != null && it.isSimilar(item)) {
                if (it.getAmount() <= 1) p.getInventory().setItem(i, null);
                else it.setAmount(it.getAmount() - 1);
                return true;
            }
        }
        return false;
    }



private boolean isUnderLevelForEquip(Player p, ItemStack item) {
    Integer req = ItemStatUtils.readRequiredLevel(item, itemKeys);
    if (req == null || req <= 0) return false;
    int lvl = stats.getLevel(p).getLevel();
    if (lvl >= req) return false;
    chat.send(p, "§cRequires Level §e" + req + "§c.");
    return true;
}

    private boolean isArmor(ItemStack it) {
        if (it == null) return false;
        String n = it.getType().name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS") || it.getType() == Material.TURTLE_HELMET;
    }

    private int armorSlotFor(ItemStack it) {
        if (it == null) return -1;
        Material t = it.getType();
        String n = t.name();
        if (n.endsWith("_HELMET") || t == Material.TURTLE_HELMET) return 10;
        if (n.endsWith("_CHESTPLATE")) return 19;
        if (n.endsWith("_LEGGINGS")) return 28;
        if (n.endsWith("_BOOTS")) return 37;
        return -1;
    }
}
