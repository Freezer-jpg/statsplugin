package de.deinname.statsplugin.commands;

import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.items.ItemStatLore;
import de.deinname.statsplugin.items.ItemStatRoller;
import de.deinname.statsplugin.listeners.ItemTemplateGuiListener;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.persistence.PersistentDataType;
import de.deinname.statsplugin.core.PluginKeys;

import java.util.*;
import java.util.stream.Collectors;

public class ItemTemplateCommand implements CommandExecutor, TabCompleter {

    // 🔹 Gemeinsamer Titel-Prefix für das GUI
    public static final String TEMPLATE_INV_TITLE = "Item Templates";

    private final JavaPlugin plugin;
    private final ItemStatKeys keys;
    private final org.bukkit.NamespacedKey templateIdKey;

    public ItemTemplateCommand(JavaPlugin plugin, ItemStatKeys keys) {
        this.plugin = plugin;this.keys = keys;
        this.templateIdKey = new PluginKeys(plugin).ITEM_TEMPLATE_ID;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "save" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("§cOnly usable in-game.");
                    return true;
                }
                if (args.length < 2) {
                    p.sendMessage("§cUsage: /itemtpl save <name>");
                    return true;
                }
                String name = args[1];

                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand == null || hand.getType() == Material.AIR) {
                    p.sendMessage("§cYou must hold an item in your hand.");
                    return true;
                }

                ItemStack toSave = hand.clone();

// ✅ falls es vorher schon mal instanziiert wurde: RangeInfo entfernen
                ItemMeta meta = toSave.getItemMeta();
                if (meta != null) {
                    meta.getPersistentDataContainer().remove(keys.STAT_RANGE_INFO);
                    meta.getPersistentDataContainer().set(templateIdKey, PersistentDataType.STRING, name);
                    toSave.setItemMeta(meta);
                }

// ✅ Lore korrekt als Template anzeigen (Range überschreibt Zahl)
                ItemStatLore.updateLore(plugin, toSave, keys);

                plugin.getConfig().set("saved-items." + name, toSave);
                plugin.saveConfig();


                p.sendMessage("§aItem template §e" + name + " §asaved.");
                return true;
            }

            case "give" -> {
                if (args.length < 2) {
                    sender.sendMessage("§cUsage: /itemtpl give <name> [player]");
                    return true;
                }
                String name = args[1];

                ItemStack stored = plugin.getConfig().getItemStack("saved-items." + name);
                if (stored == null) {
                    sender.sendMessage("§cNo item template named §e" + name + "§c found.");
                    return true;
                }

                Player target;
                if (args.length >= 3) {
                    target = Bukkit.getPlayerExact(args[2]);
                    if (target == null) {
                        sender.sendMessage("§cPlayer §e" + args[2] + " §cnot found.");
                        return true;
                    }
                } else {
                    if (!(sender instanceof Player p)) {
                        sender.sendMessage("§cPlease specify a player: /itemtpl give <name> <player>");
                        return true;
                    }
                    target = p;
                }

                ItemStack toGive = ItemStatRoller.rollIfNeeded(plugin, stored.clone(), keys);
                ItemMeta giveMeta = toGive.getItemMeta();
                if (giveMeta != null) {
                    giveMeta.getPersistentDataContainer().set(templateIdKey, PersistentDataType.STRING, name);
                    toGive.setItemMeta(giveMeta);
                }
                HashMap<Integer, ItemStack> rest = target.getInventory().addItem(toGive);
                if (!rest.isEmpty()) {
                    target.getWorld().dropItemNaturally(target.getLocation(), toGive);
                    target.sendMessage("§eYour inventory was full – the item was dropped.");
                }

                if (sender == target) {
                    sender.sendMessage("§aYou received the template §e" + name + "§a.");
                } else {
                    sender.sendMessage("§aGave item template §e" + name + " §ato §e" + target.getName() + "§a.");
                    target.sendMessage("§aYou received the item template §e" + name + "§a.");
                }
                return true;
            }

            case "list" -> {
                // 👉 Für Spieler: GUI öffnen
                if (sender instanceof Player p) {
                    int page = 0;
                    if (args.length >= 2) {
                        try {
                            page = Integer.parseInt(args[1]) - 1; // /itemtpl list 2 -> Seite 1 (Index 1)
                        } catch (NumberFormatException ignored) {}
                    }
                    ItemTemplateGuiListener.openTemplateInventory(p, page);
                    return true;
                }

                // Konsole: Textliste
                ConfigurationSection sec = plugin.getConfig().getConfigurationSection("saved-items");
                if (sec == null || sec.getKeys(false).isEmpty()) {
                    sender.sendMessage("§7No item templates have been saved yet.");
                    return true;
                }
                sender.sendMessage("§aSaved item templates:");
                for (String key : sec.getKeys(false)) {
                    sender.sendMessage(" §e- " + key);
                }
                return true;
            }

            case "delete", "remove" -> {
                if (args.length < 2) {
                    sender.sendMessage("§cUsage: /itemtpl delete <name>");
                    return true;
                }
                String name = args[1];

                String path = "saved-items." + name;
                if (plugin.getConfig().get(path) == null) {
                    sender.sendMessage("§cNo item template named §e" + name + "§c found.");
                    return true;
                }

                plugin.getConfig().set(path, null);
                plugin.saveConfig();
                sender.sendMessage("§aItem template §e" + name + " §adeleted.");
                return true;
            }

            default -> {
                sendHelp(sender);
                return true;
            }
        }
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage("§e/itemtpl save <name> §7- save the item in your hand as a template");
        s.sendMessage("§e/itemtpl give <name> [player] §7- give a template");
        s.sendMessage("§e/itemtpl list [page] §7- view all templates in the GUI");
        s.sendMessage("§e/itemtpl delete <name> §7- delete a template");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("save", "give", "list", "delete");
        }

        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("give") || sub.equals("delete") || sub.equals("remove")) {
                ConfigurationSection sec = plugin.getConfig().getConfigurationSection("saved-items");
                if (sec == null) return List.of();
                return sec.getKeys(false).stream()
                        .filter(k -> k.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT)))
                        .sorted()
                        .collect(Collectors.toList());
            }
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            return Bukkit.getOnlinePlayers().stream()
                    .map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT)))
                    .sorted()
                    .collect(Collectors.toList());
        }

        return List.of();
    }
}
