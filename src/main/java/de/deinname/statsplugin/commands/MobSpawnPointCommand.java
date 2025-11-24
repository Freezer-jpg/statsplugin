package de.deinname.statsplugin.commands;

import de.deinname.statsplugin.mobs.CustomMobType;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnGUI;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnManager;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnPoint;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnStore;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;
import java.util.stream.Collectors;

public class MobSpawnPointCommand implements CommandExecutor, TabCompleter {

    private final JavaPlugin plugin;
    private final MobSpawnStore store;
    private final MobSpawnManager manager;
    private final MobSpawnGUI gui;

    public MobSpawnPointCommand(JavaPlugin plugin, MobSpawnStore store, MobSpawnManager manager, MobSpawnGUI gui) {
        this.plugin = plugin;
        this.store = store;
        this.manager = manager;
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {

        if (args.length == 0) {
            if (sender instanceof Player p) {
                gui.openList(p, 0);
            } else {
                sender.sendMessage("Only players.");
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "add" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("§cOnly players can create spawnpoints.");
                    return true;
                }

                // /mobsp add <mobId> <level> <homeRadius> <leashRadius> <maxAlive> <respawnDelaySeconds>
                if (args.length != 7) {
                    sender.sendMessage("§cUsage: /" + label + " add <mobId> <level> <homeRadius> <leashRadius> <maxAlive> <respawnDelaySeconds>");
                    return true;
                }

                String mobId = args[1];
                CustomMobType type = CustomMobType.byId(mobId);
                if (type == null) {
                    sender.sendMessage("§cUnknown mobId: §e" + mobId);
                    return true;
                }

                Integer level = tryInt(args[2]);
                Double home = tryDouble(args[3]);
                Double leash = tryDouble(args[4]);
                Integer maxAlive = tryInt(args[5]);
                Integer delay = tryInt(args[6]);

                if (level == null || level < 1) { sender.sendMessage("§cInvalid level."); return true; }
                if (home == null || home < 0.5) { sender.sendMessage("§cInvalid homeRadius."); return true; }
                if (leash == null || leash < home) { sender.sendMessage("§cLeash must be >= Home."); return true; }
                if (maxAlive == null || maxAlive < 1 || maxAlive > 100) { sender.sendMessage("§cInvalid maxAlive (1-100)."); return true; }
                if (delay == null || delay < 0 || delay > 86400) { sender.sendMessage("§cInvalid delay (0-86400)."); return true; }

                String id = store.nextId();

                MobSpawnPoint sp = new MobSpawnPoint(
                        id, mobId, level,
                        p.getWorld().getName(),
                        p.getLocation().getX(), p.getLocation().getY(), p.getLocation().getZ(),
                        home, leash,
                        maxAlive, delay,
                        "vanilla", "vanilla", 12.0,
                        true
                );

                store.create(sp);
                manager.onSpawnPointAdded(id);

                sender.sendMessage("§aCreated spawnpoint §e" + id + " §7(" + mobId + " Lv." + level + ")");
                return true;
            }

            case "gui" -> {
                if (sender instanceof Player p) {
                    gui.openMain(p);
                }
                return true;
            }

            case "cleanup" -> {
                boolean includeOldHoglinBoars = args.length >= 2 && args[1].equalsIgnoreCase("oldboars");
                int removed = manager.cleanupLoadedSpawnpointMobs(includeOldHoglinBoars);
                sender.sendMessage("§aRemoved §e" + removed + " §aloaded spawnpoint mob(s)."
                        + (includeOldHoglinBoars ? " §7(Including old loaded Hoglin boars.)" : ""));
                sender.sendMessage("§7This only scans loaded chunks and does not force-load anything.");
                return true;
            }

            default -> {
                sender.sendMessage("§cUnknown subcommand.");
                sender.sendMessage("§7Use: /" + label + " gui");
                return true;
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("gui", "add", "cleanup").stream()
                    .filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT)))
                    .collect(Collectors.toList());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("cleanup")) {
            return Collections.singletonList("oldboars").stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT)))
                    .collect(Collectors.toList());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("add")) {
            return Arrays.stream(CustomMobType.values())
                    .map(CustomMobType::getId)
                    .filter(s -> s.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT)))
                    .sorted()
                    .collect(Collectors.toList());
        }

        return Collections.emptyList();
    }

    private Integer tryInt(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return null; }
    }

    private Double tryDouble(String s) {
        try { return Double.parseDouble(s.trim().replace(",", ".")); } catch (Exception e) { return null; }
    }
}
