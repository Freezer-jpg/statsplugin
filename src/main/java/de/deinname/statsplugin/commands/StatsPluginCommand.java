package de.deinname.statsplugin.commands;

import de.deinname.statsplugin.PlayerLevel;
import de.deinname.statsplugin.core.PluginConfigService;
import de.deinname.statsplugin.crafting.TemplateRecipeManager;
import de.deinname.statsplugin.loot.LootTableManager;
import de.deinname.statsplugin.lootbag.LootBagManager;
import de.deinname.statsplugin.mining.PlayerMining;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnManager;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnStore;
import de.deinname.statsplugin.npcshop.NpcShopManager;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestStorage;
import de.deinname.statsplugin.quests.npc.QuestNpcManager;
import de.deinname.statsplugin.quests.area.QuestAreaManager;
import de.deinname.statsplugin.quests.visual.QuestVisualService;
import de.deinname.statsplugin.teleporters.TeleporterManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;

public final class StatsPluginCommand implements CommandExecutor, TabCompleter {

    private final JavaPlugin plugin;
    private final PluginConfigService configs;
    private final LootBagManager lootBags;
    private final LootTableManager loot;
    private final NpcShopManager shops;
    private final QuestStorage questStorage;
    private final QuestManager quests;
    private final QuestVisualService visuals;
    private final TemplateRecipeManager recipes;
    private final MobSpawnStore mobSpawns;
    private final MobSpawnManager mobSpawnManager;
    private final QuestNpcManager questNpcs;
    private final TeleporterManager teleporters;
    private final QuestAreaManager questAreas;

    public StatsPluginCommand(JavaPlugin plugin, PluginConfigService configs, LootBagManager lootBags,
                              LootTableManager loot, NpcShopManager shops, QuestStorage questStorage,
                              QuestManager quests, QuestVisualService visuals, TemplateRecipeManager recipes,
                              MobSpawnStore mobSpawns, MobSpawnManager mobSpawnManager,
                              QuestNpcManager questNpcs, TeleporterManager teleporters,
                              QuestAreaManager questAreas) {
        this.plugin = plugin;
        this.configs = configs;
        this.lootBags = lootBags;
        this.loot = loot;
        this.shops = shops;
        this.questStorage = questStorage;
        this.quests = quests;
        this.visuals = visuals;
        this.recipes = recipes;
        this.mobSpawns = mobSpawns;
        this.mobSpawnManager = mobSpawnManager;
        this.questNpcs = questNpcs;
        this.teleporters = teleporters;
        this.questAreas = questAreas;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) {
            sender.sendMessage("§cNo permission.");
            return true;
        }
        if (args.length == 1 && (args[0].equalsIgnoreCase("help") || args[0].equalsIgnoreCase("commands"))) {
            sender.sendMessage("§eCore: §f/stats /statsplugin /menu");
            sender.sendMessage("§eItems: §f/itemadmin /itemtpl /recipeditor /lootbag");
            sender.sendMessage("§eMobs: §f/mobspawn /mobsp");
            sender.sendMessage("§eQuests/NPCs: §f/quest /quests /questadmin /questnpc /questarea /npcshop");
            sender.sendMessage("§eEconomy: §f/ah  §eTravel: §f/teleporters /teleporteradmin");
            sender.sendMessage("§eDungeons/Social: §f/dungeonstart /leavedungeon /party");
            return true;
        }
        if (args.length != 1 || !args[0].equalsIgnoreCase("reload")) {
            sender.sendMessage("§cUsage: /statsplugin <reload|help>");
            return true;
        }

        plugin.reloadConfig();
        configs.loadAll();
        if (lootBags != null) lootBags.reload();
        if (loot != null) loot.reload();
        if (shops != null) shops.reload();
        if (recipes != null) recipes.reload();
        if (mobSpawns != null) mobSpawns.load();
        if (mobSpawnManager != null) mobSpawnManager.start();
        if (questStorage != null && quests != null) questStorage.reloadDefinitions(quests);
        if (visuals != null) visuals.reload();
        if (questNpcs != null) questNpcs.reload();
        if (teleporters != null) teleporters.reload();
        if (questAreas != null) questAreas.reload();
        PlayerLevel.configure(
                plugin.getConfig().getInt("xp.max-level", 100),
                plugin.getConfig().getDouble("xp.base", 100.0),
                plugin.getConfig().getDouble("xp.multiplier", 1.15)
        );
        PlayerMining.configure(
                plugin.getConfig().getInt("mining.max-level", 100),
                plugin.getConfig().getDouble("mining.xp_base", 50.0),
                plugin.getConfig().getDouble("mining.xp_multiplier", 1.12)
        );
        sender.sendMessage("§aReloaded StatsPlugin configuration files.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN) || args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return List.of("reload", "help", "commands").stream()
                .filter(value -> value.startsWith(prefix))
                .toList();
    }
}
