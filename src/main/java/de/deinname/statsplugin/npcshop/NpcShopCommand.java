package de.deinname.statsplugin.npcshop;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.persistence.PersistentDataType;

import java.util.Locale;

public final class NpcShopCommand implements CommandExecutor {

    private final NpcShopManager manager;

    public NpcShopCommand(NpcShopManager manager) {
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {

        if (args.length == 0) {
            sender.sendMessage("§e/npcshop list");
            sender.sendMessage("§e/npcshop reload");
            sender.sendMessage("§e/npcshop create <shopId>");
            sender.sendMessage("§e/npcshop bind <shopId> §7(look at a villager)");
            sender.sendMessage("§e/npcshop unbind §7(look at a villager)");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "reload" -> {
                manager.reload();
                sender.sendMessage("§aNPC shops reloaded.");
                return true;
            }
            case "list" -> {
                sender.sendMessage("§eAvailable shops:");
                for (String id : manager.repo().shopIds()) sender.sendMessage("§7- §f" + id);
                return true;
            }
            case "create" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Players only.");
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage("§cUsage: /npcshop create <shopId>");
                    return true;
                }

                String shopId = args[1].toLowerCase(Locale.ROOT);
                var shop = manager.repo().getShop(shopId);
                if (shop == null) {
                    sender.sendMessage("§cUnknown shopId. Use /npcshop list");
                    return true;
                }

                Villager v = p.getWorld().spawn(p.getLocation(), Villager.class, vill -> {
                    vill.setAI(false);
                    vill.setInvulnerable(true);
                    vill.setSilent(true);
                    vill.setCollidable(false);
                    vill.setProfession(shop.profession());
                    vill.setCustomNameVisible(true);
                    vill.setCustomName("§e" + shop.name());
                    vill.getPersistentDataContainer().set(manager.KEY_SHOP_ID, PersistentDataType.STRING, shopId);
                });

                sender.sendMessage("§aShop NPC created: §f" + shopId);
                return true;
            }
            case "bind" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Players only.");
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage("§cUsage: /npcshop bind <shopId>");
                    return true;
                }

                String shopId = args[1].toLowerCase(Locale.ROOT);
                var shop = manager.repo().getShop(shopId);
                if (shop == null) {
                    sender.sendMessage("§cUnknown shopId. Use /npcshop list");
                    return true;
                }

                Villager v = findTargetVillager(p, 5);
                if (v == null) {
                    sender.sendMessage("§cLook at a villager (max 5 blocks).");
                    return true;
                }

                v.getPersistentDataContainer().set(manager.KEY_SHOP_ID, PersistentDataType.STRING, shopId);
                v.setCustomNameVisible(true);
                v.setCustomName("§e" + shop.name());
                v.setProfession(shop.profession());

                // optional: keep NPC more "shop-like"
                v.setAI(false);
                v.setInvulnerable(true);
                v.setSilent(true);
                v.setCollidable(false);

                sender.sendMessage("§aBound shop §f" + shopId + " §ato this NPC.");
                return true;
            }
            case "unbind" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Players only.");
                    return true;
                }

                Villager v = findTargetVillager(p, 5);
                if (v == null) {
                    sender.sendMessage("§cLook at a villager (max 5 blocks).");
                    return true;
                }

                v.getPersistentDataContainer().remove(manager.KEY_SHOP_ID);
                sender.sendMessage("§aUnbound shop from this NPC.");
                return true;
            }
        }

        sender.sendMessage("§cUnknown subcommand.");
        return true;
    }

    private Villager findTargetVillager(Player p, int range) {
        try {
            Entity ent = p.getTargetEntity(range);
            if (ent instanceof Villager v) return v;
        } catch (Throwable ignored) {
        }

        // fallback: raytrace in case getTargetEntity is missing
        try {
            var ray = p.rayTraceEntities(range);
            if (ray != null && ray.getHitEntity() instanceof Villager v) return v;
        } catch (Throwable ignored) {
        }

        return null;
    }
}
