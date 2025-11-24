package de.deinname.statsplugin.lootbag;

import de.deinname.statsplugin.loot.LootTableManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

public final class LootBagCommand implements CommandExecutor, TabCompleter {

    private final JavaPlugin plugin;
    private final LootBagManager lootBagManager;
    private final LootTableManager lootTableManager;

    public LootBagCommand(JavaPlugin plugin, LootBagManager lootBagManager, LootTableManager lootTableManager) {
        this.plugin = plugin;
        this.lootBagManager = lootBagManager;
        this.lootTableManager = lootTableManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list" -> {
                if (lootBagManager.getBagIds().isEmpty()) {
                    sender.sendMessage("\u00A77No lootbags configured.");
                    return true;
                }
                sender.sendMessage("\u00A7aConfigured lootbags: \u00A7e" + String.join("\u00A77, \u00A7e", lootBagManager.getBagIds()));
                return true;
            }
            case "reload" -> {
                plugin.reloadConfig();
                lootBagManager.reload();
                lootTableManager.reload();
                sender.sendMessage("\u00A7aLootbag config reloaded.");
                return true;
            }
            case "give" -> {
                return handleGive(sender, args);
            }
            default -> {
                sendHelp(sender);
                return true;
            }
        }
    }

    private boolean handleGive(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("\u00A7cUsage: /lootbag give <bagId> [player] [amount]");
            return true;
        }

        String bagId = args[1];
        if (!lootBagManager.hasBag(bagId)) {
            sender.sendMessage("\u00A7cUnknown lootbag: \u00A7e" + bagId);
            return true;
        }

        Player target;
        int amount = 1;

        if (args.length >= 3) {
            Player namedTarget = Bukkit.getPlayerExact(args[2]);
            if (namedTarget != null) {
                target = namedTarget;
                if (args.length >= 4) {
                    amount = parseAmount(sender, args[3]);
                    if (amount <= 0) {
                        return true;
                    }
                }
            } else if (sender instanceof Player playerSender) {
                target = playerSender;
                amount = parseAmount(sender, args[2]);
                if (amount <= 0) {
                    return true;
                }
            } else {
                sender.sendMessage("\u00A7cUsage from console: /lootbag give <bagId> <player> [amount]");
                return true;
            }
        } else {
            if (!(sender instanceof Player playerSender)) {
                sender.sendMessage("\u00A7cUsage from console: /lootbag give <bagId> <player> [amount]");
                return true;
            }
            target = playerSender;
        }

        List<ItemStack> stacks = lootBagManager.createBagStacks(bagId, amount);
        if (stacks.isEmpty()) {
            sender.sendMessage("\u00A7cFailed to create lootbag item.");
            return true;
        }

        for (ItemStack stack : stacks) {
            Map<Integer, ItemStack> rest = target.getInventory().addItem(stack);
            for (ItemStack leftover : rest.values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), leftover);
            }
        }

        if (sender == target) {
            sender.sendMessage("\u00A7aYou received \u00A7e" + amount + "\u00A7a x lootbag \u00A7e" + bagId + "\u00A7a.");
        } else {
            sender.sendMessage("\u00A7aGave \u00A7e" + amount + "\u00A7a x lootbag \u00A7e" + bagId + "\u00A7a to \u00A7e" + target.getName() + "\u00A7a.");
            target.sendMessage("\u00A7aYou received \u00A7e" + amount + "\u00A7a x lootbag \u00A7e" + bagId + "\u00A7a.");
        }
        return true;
    }

    private int parseAmount(CommandSender sender, String raw) {
        try {
            int amount = Integer.parseInt(raw);
            if (amount < 1) {
                sender.sendMessage("\u00A7cAmount must be at least 1.");
                return -1;
            }
            return amount;
        } catch (NumberFormatException ex) {
            sender.sendMessage("\u00A7cInvalid amount: \u00A7e" + raw);
            return -1;
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("\u00A7e/lootbag list");
        sender.sendMessage("\u00A7e/lootbag give <bagId> [player] [amount]");
        sender.sendMessage("\u00A7e/lootbag reload");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("give", "list", "reload");
        }

        if (args.length == 2 && "give".equalsIgnoreCase(args[0])) {
            return lootBagManager.getBagIds().stream()
                    .filter(id -> id.startsWith(args[1].toLowerCase(Locale.ROOT)))
                    .collect(Collectors.toList());
        }

        if (args.length == 3 && "give".equalsIgnoreCase(args[0])) {
            return Bukkit.getOnlinePlayers().stream()
                    .map(Player::getName)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT)))
                    .collect(Collectors.toList());
        }

        if (args.length == 4 && "give".equalsIgnoreCase(args[0])) {
            return List.of("1", "5", "10", "64");
        }

        return List.of();
    }
}
