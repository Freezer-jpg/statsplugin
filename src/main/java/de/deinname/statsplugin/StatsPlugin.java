package de.deinname.statsplugin;

import de.deinname.statsplugin.skills.SkillCommand;
import de.deinname.statsplugin.skills.SkillDamageManager;
import de.deinname.statsplugin.skills.SkillListener;
import de.deinname.statsplugin.skills.SkillManager;
import de.deinname.statsplugin.skills.SkillTargetFilter;
import de.deinname.statsplugin.auction.AuctionHouseCommand;
import de.deinname.statsplugin.auction.AuctionHouseListener;
import de.deinname.statsplugin.auction.AuctionHouseManager;
import de.deinname.statsplugin.backpack.BackpackKeys;
import de.deinname.statsplugin.backpack.BackpackRules;
import de.deinname.statsplugin.backpack.BackpackService;
import de.deinname.statsplugin.backpack.BackpackStorage;
import de.deinname.statsplugin.backpack.gui.BackpackListener;
import de.deinname.statsplugin.backpack.gui.BackpackMenuGui;
import de.deinname.statsplugin.backpack.gui.BackpackPageGui;
import de.deinname.statsplugin.combat.AggroManager;
import de.deinname.statsplugin.combat.CombatTagListener;
import de.deinname.statsplugin.combat.CombatTagService;
import de.deinname.statsplugin.combat.GlobalTargetListener;
import de.deinname.statsplugin.combat.LastHitTracker;
import de.deinname.statsplugin.combat.ProjectilePierceListener;
import de.deinname.statsplugin.commands.*;
import de.deinname.statsplugin.crafting.DisableVanillaCraftingListener;
import de.deinname.statsplugin.crafting.TemplateCraftListener;
import de.deinname.statsplugin.crafting.TemplateRecipeManager;
import de.deinname.statsplugin.crafting.RecipeEditorCommand;
import de.deinname.statsplugin.currency.CoinItems;
import de.deinname.statsplugin.currency.CoinPickupListener;
import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.currency.CoinScoreboardManager;
import de.deinname.statsplugin.db.SQLiteDatabase;
import de.deinname.statsplugin.dungeons.DungeonChestListener;
import de.deinname.statsplugin.dungeons.DungeonManager;
import de.deinname.statsplugin.dungeons.DungeonStartCommand;
import de.deinname.statsplugin.listeners.*;
import de.deinname.statsplugin.mobs.*;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnGUI;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnManager;
import de.deinname.statsplugin.commands.MobSpawnPointCommand;
import de.deinname.statsplugin.mobs.mobspawnpoint.SignInputService;
import de.deinname.statsplugin.mobs.mobspawnpoint.YamlMobSpawnStore;
import de.deinname.statsplugin.party.PartyListener;
import de.deinname.statsplugin.party.PartyManager;
import de.deinname.statsplugin.npcshop.ConfigTemplateItemProvider;
import de.deinname.statsplugin.npcshop.NpcShopCommand;
import de.deinname.statsplugin.npcshop.NpcShopListener;
import de.deinname.statsplugin.npcshop.NpcShopManager;
import de.deinname.statsplugin.quests.QuestCommand;
import de.deinname.statsplugin.quests.QuestDropListener;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestRewardService;
import de.deinname.statsplugin.quests.QuestStorage;
import de.deinname.statsplugin.quests.gui.*;
import de.deinname.statsplugin.quests.npc.QuestNpcManager;
import de.deinname.statsplugin.quests.npc.QuestNpcAdminGui;
import de.deinname.statsplugin.quests.npc.QuestNpcProtectionListener;
import de.deinname.statsplugin.quests.visual.QuestVisualService;
import de.deinname.statsplugin.quests.area.QuestAreaCommand;
import de.deinname.statsplugin.quests.area.QuestAreaGui;
import de.deinname.statsplugin.quests.area.QuestAreaListener;
import de.deinname.statsplugin.quests.area.QuestAreaManager;
import de.deinname.statsplugin.quests.object.QuestObjectCommand;
import de.deinname.statsplugin.quests.object.QuestObjectGui;
import de.deinname.statsplugin.quests.object.QuestObjectListener;
import de.deinname.statsplugin.quests.object.QuestObjectManager;
import de.deinname.statsplugin.quests.item.QuestItemObjectiveListener;
import de.deinname.statsplugin.quests.item.QuestItemObjectiveService;
import org.bukkit.GameRule;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import de.deinname.statsplugin.util.DamageNumbers;
import de.deinname.statsplugin.util.ChatStacker;
import de.deinname.statsplugin.combat.CombatParticipationTracker;
import de.deinname.statsplugin.abilities.DamageBoostState;
import de.deinname.statsplugin.core.PerformanceMonitor;
import de.deinname.statsplugin.core.ServiceRegistry;
import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.mana.ManaManager;
import de.deinname.statsplugin.core.PluginKeys;
import de.deinname.statsplugin.core.PluginConfigService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import de.deinname.statsplugin.loot.LootTableManager;
import de.deinname.statsplugin.loot.LootListener;
import de.deinname.statsplugin.lootbag.LootBagCommand;
import de.deinname.statsplugin.lootbag.LootBagListener;
import de.deinname.statsplugin.lootbag.LootBagManager;
import de.deinname.statsplugin.listeners.ItemTemplateGuiListener;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import de.deinname.statsplugin.commands.MenuCommand;
import de.deinname.statsplugin.menu.MenuItemListener;
import de.deinname.statsplugin.menu.MenuItemService;
import de.deinname.statsplugin.menu.MenuSpawnListener;
import de.deinname.statsplugin.menu.StatsMenuGui;
import de.deinname.statsplugin.menu.*;
import de.deinname.statsplugin.teleporters.*;
import de.deinname.statsplugin.gathering.GatheringZoneEffectManager;
import de.deinname.statsplugin.mining.MiningAdminCommand;
import de.deinname.statsplugin.mining.MiningAdminGui;
import de.deinname.statsplugin.mining.MiningManager;
import de.deinname.statsplugin.mining.MiningStore;
import de.deinname.statsplugin.foraging.ForagingAdminCommand;
import de.deinname.statsplugin.foraging.ForagingAdminGui;
import de.deinname.statsplugin.foraging.ForagingManager;
import de.deinname.statsplugin.foraging.ForagingStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Objects;


public class StatsPlugin extends JavaPlugin {
    private StatsManager statsManager;
    private StatsStorage storage;
    private DamageNumbers damageNumbers;
    public static DungeonManager dungeonManager;
    private PartyManager partyManager;
    private AggroManager aggroManager;
    private CurrencyManager currencyManager;
    private CoinItems coinItems;
    private ProtocolManager protocolManager;
    private AuctionHouseManager auctionHouseManager;
    private SQLiteDatabase db;
    private de.deinname.statsplugin.menu.EquipmentStorage equipmentStorage;
    private de.deinname.statsplugin.quests.QuestManager questManager;
    private de.deinname.statsplugin.quests.QuestStorage questStorage;
    private BackpackStorage backpackStorage;
    private MobSpawnManager mobSpawnManager;
    private YamlMobSpawnStore mobSpawnStore;
    private BoarRigService boarRigService;
    private PluginKeys pluginKeys;
    private LootBagManager lootBagManager;
    private LootTableManager lootTableManager;
    private ServiceRegistry services;
    private PerformanceMonitor performance;
    private QuestVisualService questVisualService;
    private QuestNpcManager questNpcManager;
    private PluginConfigService configService;
    private NpcShopManager npcShopManager;
    private TemplateRecipeManager templateRecipeManager;
    private GatheringZoneEffectManager gatheringZoneEffectManager;
    private MiningManager miningManager;
    private ForagingManager foragingManager;
    private QuestAreaManager questAreaManager;
    private QuestObjectManager questObjectManager;
    private final Set<String> registeredCommands = new HashSet<>();

    private TeleporterManager teleporterManager;
    private TeleporterProgressStorage teleporterProgress;




    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.configService = new PluginConfigService(this);
        configService.loadAll();
        applyDefaultModuleConfig();
        createDungeonWorld();

        boolean auctionEnabled = getConfig().getBoolean("modules.auction-house", true);
        boolean npcShopEnabled = getConfig().getBoolean("modules.npc-shop", true);
        boolean mobsEnabled = getConfig().getBoolean("modules.mobs", true);
        boolean questsEnabled = getConfig().getBoolean("modules.quests", true);
        boolean lootbagsEnabled = getConfig().getBoolean("modules.lootbags", true);
        boolean miningEnabled = getConfig().getBoolean("modules.mining", true);
        boolean foragingEnabled = getConfig().getBoolean("modules.foraging", true);
        logPlatformStartup(miningEnabled, foragingEnabled);

        this.performance = new PerformanceMonitor(this);
        logModuleState(auctionEnabled, npcShopEnabled, mobsEnabled, questsEnabled, lootbagsEnabled, miningEnabled, foragingEnabled);

        if (mobsEnabled) {
            boarRigService = new BoarRigService(this);
            boarRigService.start();
            getServer().getPluginManager().registerEvents(boarRigService, this);
        }
        ItemStatKeys itemKeys = new ItemStatKeys(this);
        this.pluginKeys = new PluginKeys(this);
        this.services = new ServiceRegistry();
        services.register(PluginKeys.class, pluginKeys);
        ManaManager manaManager = new ManaManager(this);
        this.currencyManager = new CurrencyManager(this);
        this.coinItems = new CoinItems(this);
        this.aggroManager = new AggroManager();
        CombatTagService combatTagService = new CombatTagService(this);
        storage = new StatsStorage(this);
        statsManager = new StatsManager();
        statsManager.setStorage(storage);
        damageNumbers = new DamageNumbers(this);
        CustomMobManager mobManager = new CustomMobManager(this);
        services.register(CustomMobManager.class, mobManager);
        this.lootBagManager = new LootBagManager(this, itemKeys, pluginKeys);
        this.lootTableManager = new LootTableManager(this, itemKeys, lootBagManager);
        ItemTemplateCommand itemTplCmd = new ItemTemplateCommand(this, itemKeys);
        dungeonManager = new DungeonManager(this, mobManager, lootTableManager);
        partyManager = new PartyManager(this);
        SkeletonAssassinLogic assassinLogic = new SkeletonAssassinLogic(this, mobManager, aggroManager);
        SkeletonNecromancerLogic necroLogic = new SkeletonNecromancerLogic(this, mobManager);
        SkeletonPaladinLogic paladinLogic = new SkeletonPaladinLogic(this, mobManager, aggroManager);
        SkeletonMageLogic mageLogic = new SkeletonMageLogic(this, mobManager, aggroManager);
        RichardBossLogic richardBossLogic = new RichardBossLogic(this, mobManager, aggroManager);
        TemplateRecipeManager recipeManager = new TemplateRecipeManager(this);
        this.templateRecipeManager = recipeManager;
        this.protocolManager = ProtocolLibrary.getProtocolManager();
        File dbFile = new File(getDataFolder(), "stats.db");
        db = new SQLiteDatabase(this, dbFile);
        performance.measure("sqlite.init", db::init);
        mobSpawnStore = new YamlMobSpawnStore(this);
        mobSpawnStore.load();
        getLogger().info("[Startup] mobs loaded=" + mobSpawnStore.all().size());

        mobSpawnManager = new MobSpawnManager(this, mobSpawnStore, mobManager);
        services.register(MobSpawnManager.class, mobSpawnManager);
        if (mobsEnabled) {
            getServer().getPluginManager().registerEvents(mobSpawnManager, this);
            mobSpawnManager.start();
        }

        SignInputService input = new SignInputService(this);
        MobSpawnGUI gui = new MobSpawnGUI(this, mobSpawnStore, mobSpawnManager, input);
        if (mobsEnabled) {
            getServer().getPluginManager().registerEvents(gui, this);
        }

        MobSpawnPointCommand mobSpawnCmd = new MobSpawnPointCommand(this, mobSpawnStore, mobSpawnManager, gui);
        if (mobsEnabled) {
            registerCommand("mobsp", mobSpawnCmd, mobSpawnCmd);
        }

        equipmentStorage = new de.deinname.statsplugin.menu.EquipmentStorage(this);
        equipmentStorage.load();

        questManager = new de.deinname.statsplugin.quests.QuestManager();
        questManager.setAvailabilityServices(this, statsManager);
        services.register(QuestManager.class, questManager);
        questStorage = new de.deinname.statsplugin.quests.QuestStorage(this);
        questStorage.load(questManager);
        questManager.setPersistenceSaver(() -> questStorage.save(questManager));
        getLogger().info("[Startup] quests loaded=" + questManager.allDefs().size());

        CoinScoreboardManager scoreboardManager = new CoinScoreboardManager(this, currencyManager, questManager);
        getServer().getPluginManager().registerEvents(scoreboardManager, this);


        CompletedQuestsGui completedQuestsGui = new CompletedQuestsGui(questManager);
        QuestGuiKeys questGuiKeys = new QuestGuiKeys(this);
        MenuItemService menuItemService = new MenuItemService(this);
        ModelIdResolver modelIdResolver = new ModelIdResolver();

        ChatStacker chatStacker = new ChatStacker();
        chatStacker.hookProtocol(this);

        StatsMenuGui statsMenuGui = new StatsMenuGui(this, statsManager, menuItemService,
                questsEnabled, miningEnabled || foragingEnabled);
        ProfileMenuGui profileMenuGui = new ProfileMenuGui(statsManager, miningEnabled, foragingEnabled);
        AttributeMenuGui attributeMenuGui = new AttributeMenuGui(this, statsManager, currencyManager, statsMenuGui);
        EquipmentGui equipmentGui = new EquipmentGui(equipmentStorage);

        // Teleporters
        TeleporterStore teleporterStore = new TeleporterStore(this);
        teleporterStore.load();
        this.teleporterManager = new TeleporterManager(teleporterStore);
        this.teleporterProgress = new TeleporterProgressStorage(this);
        this.teleporterProgress.load();
        getLogger().info("[Startup] teleporters loaded=" + teleporterStore.all().size());
        TeleporterGui teleporterGui = new TeleporterGui(this, teleporterManager, teleporterProgress, currencyManager, statsMenuGui);

        this.questNpcManager = new QuestNpcManager(this);
        this.questVisualService = new QuestVisualService(this, questManager, questNpcManager);
        questNpcManager.setVisuals(questVisualService);
        if (questsEnabled) questNpcManager.start();
        QuestNpcAdminGui questNpcAdminGui = new QuestNpcAdminGui(questNpcManager);
        this.questAreaManager = new QuestAreaManager(this, questManager, statsManager, currencyManager,
                mobSpawnStore, teleporterManager, teleporterProgress);
        QuestAreaGui questAreaGui = new QuestAreaGui(questAreaManager);
        if (questsEnabled) questAreaManager.start();
        this.questObjectManager = new QuestObjectManager(this, questManager, statsManager, currencyManager,
                mobSpawnStore, teleporterManager, teleporterProgress);
        QuestObjectGui questObjectGui = new QuestObjectGui(this, questObjectManager);
        questManager.setVisualUpdater(playerId -> {
            questVisualService.requestUpdate(playerId);
            Player player = getServer().getPlayer(playerId);
            if (player != null && questObjectManager != null) questObjectManager.updateVisibility(player);
        });
        if (questsEnabled) questObjectManager.start();
        QuestItemObjectiveService questItemObjectives = new QuestItemObjectiveService(
                this, questManager, equipmentStorage, statsManager, currencyManager,
                mobSpawnStore, teleporterManager, teleporterProgress);
        questManager.setItemObjectiveServices(questItemObjectives::refresh, questItemObjectives::actualCount);
        questVisualService.setItemObjectives(questItemObjectives);

        QuestRewardService questRewardService = new QuestRewardService(this, questManager, statsManager, currencyManager);
        RewardGui rewardGui = new RewardGui(this, questManager, questRewardService);
        QuestsGui questsGui = new QuestsGui(questManager, questGuiKeys);
        LastHitTracker lastHitTracker = new LastHitTracker(this);
        SkillTargetFilter skillTargetFilter = new SkillTargetFilter(this);
        SkillDamageManager skillDamageManager = new SkillDamageManager(
                this, statsManager, mobManager, damageNumbers, lastHitTracker, aggroManager, skillTargetFilter);
        SkillManager skillManager = new SkillManager(
                this, statsManager, manaManager, itemKeys, skillTargetFilter, skillDamageManager);
        CombatParticipationTracker participationTracker = new CombatParticipationTracker();
        // Backpack
        BackpackKeys backpackKeys = new BackpackKeys(this);
        this.backpackStorage = new BackpackStorage(this);
        this.backpackStorage.load();
        BackpackService backpackService = new BackpackService(backpackKeys, modelIdResolver);
        BackpackRules backpackRules = new BackpackRules(backpackService, this.backpackStorage);
        BackpackMenuGui backpackMenuGui = new BackpackMenuGui(backpackService);
        BackpackPageGui backpackPageGui = new BackpackPageGui();
        BackpackListener backpackListener = new BackpackListener(equipmentStorage, backpackService, this.backpackStorage, backpackMenuGui, backpackPageGui);

        getServer().getPluginManager().registerEvents(backpackListener, this);



        if (auctionEnabled) {
            this.auctionHouseManager = new AuctionHouseManager(this, db, currencyManager);
            getServer().getPluginManager().registerEvents(new AuctionHouseListener(this, auctionHouseManager.gui()), this);
            registerCommand("ah", new AuctionHouseCommand(auctionHouseManager),
                    suggestions(args -> args.length == 1 ? List.of("sell", "mailbox", "my") : List.of()));
        }





        // NPC Shop (keeps the rest of the plugin untouched)
        if (npcShopEnabled) try {
            var templateProvider = new ConfigTemplateItemProvider(this);
            this.npcShopManager = new NpcShopManager(this, currencyManager, templateProvider);
            getServer().getPluginManager().registerEvents(new NpcShopListener(npcShopManager), this);
            registerCommand("npcshop", new NpcShopCommand(npcShopManager),
                    suggestions(args -> {
                        if (args.length == 1) return List.of("list", "reload", "create", "bind", "unbind");
                        if (args.length == 2 && List.of("create", "bind").contains(args[0].toLowerCase())) {
                            return npcShopManager.repo().shopIds();
                        }
                        return List.of();
                    }));
        } catch (Throwable t) {
            getLogger().warning("NPC shop failed to enable: " + t.getMessage());
        }

        var questIntegrations = new de.deinname.statsplugin.quests.integration.QuestIntegrationService(
                this, questManager, lootBagManager, npcShopManager, teleporterManager, teleporterProgress);
        questManager.setIntegrations(questIntegrations);
        var teleporterAccess = new TeleporterAccessService(
                this, teleporterManager, teleporterProgress, statsManager, questManager);
        questIntegrations.setTeleporterAccess(teleporterAccess);
        questRewardService.setTeleporterAccess(teleporterAccess);
        this.gatheringZoneEffectManager = new GatheringZoneEffectManager(this);
        MiningAdminGui miningAdminGui = null;
        if (miningEnabled) {
            MiningStore miningStore = new MiningStore(this);
            miningStore.load();
            this.miningManager = new MiningManager(this, statsManager, questManager, miningStore, itemKeys,
                    this.gatheringZoneEffectManager);
            this.miningManager.setQuestIntegration(questIntegrations);
            miningAdminGui = new MiningAdminGui(this, this.miningManager);
            getServer().getPluginManager().registerEvents(miningAdminGui, this);
            MiningAdminCommand miningAdminCommand = new MiningAdminCommand(this.miningManager, miningAdminGui, statsManager);
            registerCommand("miningadmin", miningAdminCommand, miningAdminCommand);
            getServer().getPluginManager().registerEvents(this.miningManager, this);
            getLogger().info("[Mining] Block protection listener registered");
            getLogger().info("[Mining] Mining listener registered");
            getLogger().info("[Mining] Mining enabled: " + this.miningManager.miningEnabled());
            getLogger().info("[Mining] protectNonMiningBlocks: " + this.miningManager.protectNonMiningBlocksEnabled());
            getLogger().info("[Mining] Loaded mining resources: " + miningStore.resources().size());
            getLogger().info("[Mining] Loaded mining zones: " + miningStore.zones().size());
        }
        if (foragingEnabled) {
            ForagingStore foragingStore = new ForagingStore(this);
            foragingStore.load();
            this.foragingManager = new ForagingManager(this, statsManager, questManager, foragingStore,
                    this.gatheringZoneEffectManager);
            this.foragingManager.setQuestIntegration(questIntegrations);
            ForagingAdminGui foragingAdminGui = new ForagingAdminGui(this, this.foragingManager);
            getServer().getPluginManager().registerEvents(foragingAdminGui, this);
            ForagingAdminCommand foragingAdminCommand = new ForagingAdminCommand(this.foragingManager, statsManager, foragingAdminGui);
            registerCommand("foragingadmin", foragingAdminCommand, foragingAdminCommand);
            getServer().getPluginManager().registerEvents(this.foragingManager, this);
            getLogger().info("[Foraging] Foraging listener registered");
            getLogger().info("[Foraging] Loaded foraging resources: " + foragingStore.resources().size());
            getLogger().info("[Foraging] Loaded foraging zones: " + foragingStore.zones().size());
        }
        var teleporterAdminGui = new TeleporterAdminGui(this, teleporterManager, currencyManager);
        getServer().getPluginManager().registerEvents(teleporterAdminGui, this);
        if (npcShopManager != null) npcShopManager.gui().setQuestIntegration(questIntegrations);


        registerCommand("itemtpl", itemTplCmd, itemTplCmd);
        getLogger().info("[Startup] items/templates loaded");
        StatsPluginCommand statsPluginCommand = new StatsPluginCommand(
                    this,
                    configService,
                    lootBagManager,
                    lootTableManager,
                    npcShopManager,
                    questStorage,
                    questManager,
                    questVisualService,
                    templateRecipeManager,
                    mobSpawnStore,
                    mobSpawnManager,
                    questNpcManager,
                    teleporterManager,
                    questAreaManager
            );
        registerCommand("statsplugin", statsPluginCommand, statsPluginCommand);
        RecipeEditorCommand recipeEditorCommand = new RecipeEditorCommand(this, templateRecipeManager);
        registerCommand("recipeditor", recipeEditorCommand, recipeEditorCommand);


        // Gamerule – je nach API: typisiert ODER String-Variante
        for (World w : getServer().getWorlds()) {
            try {
                w.setGameRule(GameRule.NATURAL_REGENERATION, Boolean.FALSE);
            } catch (Throwable t) {
                w.setGameRuleValue("naturalRegeneration", "false");
            }
        }

        // Listener
        getServer().getPluginManager().registerEvents(new PlayerListener(statsManager), this);
        getServer().getPluginManager().registerEvents(new DamageListener(statsManager, damageNumbers, mobManager, aggroManager, this, chatStacker), this);
        getServer().getPluginManager().registerEvents(new CombatTagListener(combatTagService), this);
        AttackListener attackListener = new AttackListener(this, statsManager, damageNumbers, mobManager, lastHitTracker);
        getServer().getPluginManager().registerEvents(attackListener, this);
        getServer().getPluginManager().registerEvents(new XPListener(this, statsManager, mobManager, lastHitTracker, participationTracker, chatStacker), this);
        getServer().getPluginManager().registerEvents(new ItemRecalcListener(this, statsManager, manaManager, itemKeys, equipmentStorage), this);
        getServer().getPluginManager().registerEvents(new SkillListener(this, skillManager), this);
        getServer().getPluginManager().registerEvents(new LevelRequirementEquipListener(this, statsManager, itemKeys, chatStacker), this);
        getServer().getPluginManager().registerEvents(new DamageBoostState(), this);
        getServer().getPluginManager().registerEvents(new FoodAndRegenListener(), this);
        getServer().getPluginManager().registerEvents(
                new LootListener(this, lootTableManager, mobManager, coinItems, itemKeys,
                        statsManager, currencyManager), this);
        if (lootbagsEnabled) {
            getServer().getPluginManager().registerEvents(
                    new LootBagListener(lootBagManager, questIntegrations), this);
        }
        getServer().getPluginManager().registerEvents(new ItemTemplateGuiListener(this, recipeManager, itemKeys), this);
        getServer().getPluginManager().registerEvents(new BowForceListener(this), this);
        if (dungeonManager.isAvailable()) {
            getServer().getPluginManager().registerEvents(new DungeonChestListener(lootTableManager, dungeonManager.getDungeonChestKey(), dungeonManager.getDungeonChestRolledKey()), this);
        }
        getServer().getPluginManager().registerEvents(new PartyListener(this, partyManager), this);
        if (mobsEnabled) {
            getServer().getPluginManager().registerEvents(new SkeletonArcherShootListener(this, mobManager), this);
            getServer().getPluginManager().registerEvents(necroLogic, this);
            getServer().getPluginManager().registerEvents(new ProjectilePierceListener(this, mobManager), this);
            getServer().getPluginManager().registerEvents(new GlobalTargetListener(mobManager), this);
            getServer().getPluginManager().registerEvents(paladinLogic, this);
        }
        getServer().getPluginManager().registerEvents(new CoinPickupListener(this, currencyManager, coinItems), this);
        getServer().getPluginManager().registerEvents(
                new TemplateCraftListener(this, recipeManager, itemKeys).withQuestIntegration(questIntegrations), this);
        getServer().getPluginManager().registerEvents(new DisableVanillaCraftingListener(this), this);
        if (lootbagsEnabled) {
            getServer().getPluginManager().registerEvents(new LootRollListener(this, itemKeys), this);
        }
        getServer().getPluginManager().registerEvents(new MenuItemListener(menuItemService, statsMenuGui), this);
        getServer().getPluginManager().registerEvents(new MenuSpawnListener(this, menuItemService), this);
        getServer().getPluginManager().registerEvents(new MenuListener(menuItemService, statsMenuGui, equipmentGui, questsGui, backpackListener, backpackService, backpackRules, equipmentStorage, modelIdResolver, attributeMenuGui, profileMenuGui, teleporterGui, statsManager, itemKeys, chatStacker), this);
        getServer().getPluginManager().registerEvents(
                new TeleporterUnlockListener(teleporterManager, teleporterAccess), this);
        getServer().getPluginManager().registerEvents(
                new TeleporterGuiListener(teleporterGui, teleporterManager, teleporterProgress,
                        currencyManager, combatTagService, questIntegrations, teleporterAccess), this);
        getServer().getPluginManager().registerEvents(new AttributeMenuListener(this, statsManager, currencyManager, attributeMenuGui, chatStacker), this);
        if (questsEnabled) {
            getServer().getPluginManager().registerEvents(questVisualService, this);
            questVisualService.start();
            getServer().getPluginManager().registerEvents(new QuestNpcProtectionListener(this, questNpcManager), this);
            getServer().getPluginManager().registerEvents(questNpcAdminGui, this);
            getServer().getPluginManager().registerEvents(new QuestDropListener(this, questManager, mobManager, lastHitTracker), this);
            getServer().getPluginManager().registerEvents(new de.deinname.statsplugin.quests.npc.QuestNpcListener(
                    this, questNpcManager, questManager, rewardGui, statsManager, currencyManager, questItemObjectives), this);
            getServer().getPluginManager().registerEvents(new QuestItemObjectiveListener(this, questItemObjectives), this);
            getServer().getPluginManager().registerEvents(
                    new de.deinname.statsplugin.quests.gui.RewardGuiListener(
                            questRewardService, questsGui, rewardGui), this);
            getServer().getPluginManager().registerEvents(new CompletedQuestsGuiListener(questsGui), this);
            getServer().getPluginManager().registerEvents(
                    new QuestsGuiListener(this, questManager, questsGui, completedQuestsGui, questGuiKeys, rewardGui), this);
            getServer().getPluginManager().registerEvents(new QuestAreaListener(questAreaManager), this);
            getServer().getPluginManager().registerEvents(questAreaGui, this);
            getServer().getPluginManager().registerEvents(new QuestObjectListener(questObjectManager), this);
            getServer().getPluginManager().registerEvents(questObjectGui, this);
        }
        getServer().getPluginManager().registerEvents(new de.deinname.statsplugin.combat.LastHitListener(this, lastHitTracker, participationTracker), this);




        // Commands

        if (questsEnabled) {
            var questAdminCommand = new de.deinname.statsplugin.quests.admin.QuestAdminCommand(
                    questManager, questStorage, questVisualService);
            TabCompleter questAdminTabs = suggestions(args -> {
                if (args.length == 1) return List.of("reload", "validate", "reset", "give");
                if (args.length == 2 && !args[0].equalsIgnoreCase("reload")
                        && !args[0].equalsIgnoreCase("validate")) return onlinePlayerNames();
                if (args.length == 3) {
                    List<String> ids = questIds();
                    if (args[0].equalsIgnoreCase("reset")) {
                        ids = new ArrayList<>(ids);
                        ids.add("all");
                    }
                    return ids;
                }
                return List.of();
            });
            registerCommand("questadmin", questAdminCommand, questAdminTabs);
            registerCommand("quests", questAdminCommand,
                    suggestions(args -> args.length == 1 ? List.of("reload", "validate") : List.of()));
        }

        registerCommand("menu", new MenuCommand(statsMenuGui), emptySuggestions());

        registerCommand("teleporters", new TeleportersCommand(teleporterGui),
                suggestions(args -> args.length == 1 ? teleporterManager.ids() : List.of()));
        TeleporterAdminCommand tpAdmin = new TeleporterAdminCommand(
                teleporterManager, teleporterProgress, teleporterAccess, teleporterAdminGui);
        registerCommand("teleporteradmin", tpAdmin, tpAdmin);

        if (questsEnabled) {
            registerCommand("quest", new QuestCommand(this, questManager),
                    suggestions(args -> {
                        if (args.length == 1) return List.of("accept", "decline", "skip", "track", "untrack");
                        if (args.length == 2 && !args[0].equalsIgnoreCase("skip")) return questIds();
                        return List.of();
                    }));
            registerCommand("questnpc",
                    new de.deinname.statsplugin.quests.npc.QuestNpcCommand(questNpcManager, questNpcAdminGui),
                    suggestions(args -> {
                        if (args.length == 1) return List.of("list", "create", "delete", "respawn", "reload", "teleport");
                        if (args.length == 2 && List.of("delete", "respawn", "teleport")
                                .contains(args[0].toLowerCase())) return questNpcIds();
                        if (args.length == 3 && args[0].equalsIgnoreCase("create")) {
                            return Arrays.stream(org.bukkit.entity.EntityType.values())
                                    .filter(org.bukkit.entity.EntityType::isAlive)
                                    .map(Enum::name)
                                    .toList();
                        }
                        return List.of();
                    }));
            QuestAreaCommand questAreaCommand = new QuestAreaCommand(questAreaManager, questAreaGui);
            registerCommand("questarea", questAreaCommand, questAreaCommand);
            QuestObjectCommand questObjectCommand = new QuestObjectCommand(questObjectManager, questObjectGui);
            registerCommand("questobject", questObjectCommand, questObjectCommand);
        }

        var statsCmd = new StatsCommand(statsManager, manaManager);
        registerCommand("stats", statsCmd, statsCmd);

        SkillCommand skillCommand = new SkillCommand(skillManager);
        registerCommand("skill", skillCommand, skillCommand);
        var itemCmd = new ItemAdminCommand(this, statsManager, manaManager, itemKeys, skillManager);
        registerCommand("itemadmin", itemCmd, itemCmd);

        var lootBagCommand = new LootBagCommand(this, lootBagManager, lootTableManager);
        if (lootbagsEnabled) {
            registerCommand("lootbag", lootBagCommand, lootBagCommand);
        }


        MobSpawnCommand mobCmd = new MobSpawnCommand(mobManager);
        if (mobsEnabled) {
            registerCommand("mobspawn", mobCmd, mobCmd);
        }


        PartyCommand partyCommand = new PartyCommand(partyManager);
        registerCommand("party", partyCommand, partyCommand);


        // NEU in onEnable:
        registerCommand("dungeonstart", new DungeonStartCommand(dungeonManager, partyManager), emptySuggestions());


        registerCommand("leavedungeon", (sender, cmd, lbl, args) -> {
            if (!(sender instanceof Player p)) return true;

            dungeonManager.returnPlayer(p);
            p.sendMessage("§aYou left the dungeon.");

            return true;
        }, emptySuggestions());
        registerUnavailableCommands();
        validateCommandRegistration();


        // HUD & Ticks (alle 10 Ticks = 0,5s)
        // HUD & Ticks (alle 10 Ticks = 0,5s)
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (var p : getServer().getOnlinePlayers()) {

                if (!p.isOnline() || p.isDead()) {
                    continue;
                }
                statsManager.applyNoVanillaCooldown(p);

                // Stats & Mana holen
                PlayerStats stats = statsManager.getStats(p);
                if (stats == null) continue;

                // --- Mana-Regeneration (deine vorhandene Logik) ---
                manaManager.tick(p);

                // --- Mana-Max mit Intelligence/Wisdom-Boni synchronisieren ---
                double correctManaMax = stats.getMana(); // beinhaltet Intelligence + Wisdom Boni
                if (Math.abs(manaManager.getMax(p) - correctManaMax) > 0.01) {
                    manaManager.setMax(p, correctManaMax);
                }

                // --- Eigene Health-Regeneration ---
                double hpr = stats.getHealthRegen(); // HP-Reg pro Sekunde
                if (hpr > 0) {
                    double dt = 0.5;          // 10 Ticks = 0,5s
                    double add = hpr * dt;
                    stats.heal(add);          // arbeitet auf currentHealth
                }

                // --- Werte für Anzeige berechnen ---
                double curHpD = stats.getCurrentHealth();
                double maxHpD = stats.getHealth();          // Max-HP (Base + Items)
                if (maxHpD <= 0) maxHpD = 1.0;
                if (curHpD < 0) curHpD = 0;

                double curManaD = manaManager.get(p);
                double maxManaD = manaManager.getMax(p);
                if (maxManaD <= 0) maxManaD = 1.0;
                if (curManaD < 0) curManaD = 0;

                double hpFrac = curHpD / maxHpD;   // 0..1
                double manaFrac = curManaD / maxManaD;

                // --- 1) Vanilla-Herzen als HP-Prozent-Balken ---
                var attr = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                if (attr != null) {
                    double maxHearts = 20.0;
                    attr.setBaseValue(maxHearts);

                    double hearts = hpFrac * maxHearts;

                    // Wenn noch lebend, nie komplett 0 Herzen anzeigen,
                    // sonst denkt Bukkit evtl. der Spieler ist tot.
                    if (curHpD > 0 && hearts < 1.0) {
                        hearts = 1.0;
                    }

                    // clamp
                    hearts = Math.max(0.0, Math.min(maxHearts, hearts));
                    p.setHealth(hearts);
                }

                // --- 2) Hungerleisten als Mana-Prozent-Balken ---
                int food = (int) Math.round(manaFrac * 20.0);
                food = Math.max(0, Math.min(20, food));

                p.setFoodLevel(food);
                p.setSaturation(0f);   // kein Vanilla-Autoplay
                p.setExhaustion(0f);

                // --- 3) ActionBar-HUD mit echten Werten + Prozent ---
                int hp = (int) Math.ceil(curHpD);
                int hpMax = (int) Math.ceil(maxHpD);
                int m = (int) Math.ceil(curManaD);
                int mMax = (int) Math.ceil(maxManaD);

                int hpPct = (int) Math.round(hpFrac * 100.0);
                int manaPct = (int) Math.round(manaFrac * 100.0);

                Component bar = Component.text()
                        .append(Component.text("❤HP ", NamedTextColor.RED))
                        .append(Component.text(hp + "/" + hpMax))
                        .append(Component.text("   |   "))
                        .append(Component.text("✪Mana ", NamedTextColor.BLUE))
                        .append(Component.text(m + "/" + mMax))
                        .build();

                p.sendActionBar(bar);


            }
        }, 0L, 10L);


        // Auto-Save
        new BukkitRunnable() {
            @Override
            public void run() {
                statsManager.saveAll();
            }
        }
                .runTaskTimerAsynchronously(this, 20L * 60 * 5, 20L * 60 * 5);

        // XP-Formel
        int max = getConfig().getInt("xp.max-level", 100);
        double base = getConfig().getDouble("xp.base", 100.0);
        double mult = getConfig().getDouble("xp.multiplier", 1.15);
        PlayerLevel.configure(max, base, mult);

        // Mining skill config
        int mMax = getConfig().getInt("mining.max-level", 100);
        double mBase = getConfig().getDouble("mining.xp_base", 50.0);
        double mMult = getConfig().getDouble("mining.xp_multiplier", 1.12);
        de.deinname.statsplugin.mining.PlayerMining.configure(mMax, mBase, mMult);

        logStartupSummary(auctionEnabled, mobsEnabled, questsEnabled, lootbagsEnabled, miningEnabled);
        getLogger().info("StatsPlugin aktiviert! Spieler: " + statsManager.getPlayerCount());


    }

    @Override
    public void onDisable() {
        if (statsManager != null) {
            shutdownSafely("stats save", statsManager::saveAll);
            shutdownSafely("stats clear", statsManager::clearAll);
        }
        if (backpackStorage != null) shutdownSafely("backpack save", backpackStorage::save);
        if (currencyManager != null) shutdownSafely("currency save", currencyManager::save);
        if (equipmentStorage != null) shutdownSafely("equipment save", equipmentStorage::save);
        if (questStorage != null && questManager != null) {
            shutdownSafely("quest save", () -> questStorage.save(questManager));
        }
        if (teleporterProgress != null) shutdownSafely("teleporter progress save", teleporterProgress::save);
        if (mobSpawnManager != null) shutdownSafely("mob spawn manager", mobSpawnManager::shutdown);
        if (auctionHouseManager != null) shutdownSafely("auction house", auctionHouseManager::shutdown);
        if (mobSpawnStore != null) shutdownSafely("mob spawn save", mobSpawnStore::save);
        if (boarRigService != null) shutdownSafely("boar rig", boarRigService::stop);
        if (questVisualService != null) shutdownSafely("quest visuals", questVisualService::shutdown);
        if (questNpcManager != null) shutdownSafely("quest NPCs", questNpcManager::shutdown);
        if (questObjectManager != null) shutdownSafely("quest objects", questObjectManager::shutdown);
        if (miningManager != null) shutdownSafely("mining", miningManager::shutdown);
        if (foragingManager != null) shutdownSafely("foraging", foragingManager::shutdown);
        if (gatheringZoneEffectManager != null) shutdownSafely("gathering effects", gatheringZoneEffectManager::shutdown);
        if (services != null) shutdownSafely("service registry", services::clear);

    }

    private void shutdownSafely(String subsystem, Runnable action) {
        try {
            action.run();
        } catch (Throwable error) {
            getLogger().warning("[Shutdown] Failed to close " + subsystem + ": " + error.getMessage());
        }
    }


    public StatsManager getStatsManager() { return statsManager; }

    private void registerCommand(String name, CommandExecutor executor, TabCompleter tabCompleter) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().warning("[Commands] Command '/" + name + "' is missing from plugin.yml.");
            return;
        }
        command.setExecutor(executor);
        TabCompleter delegate = tabCompleter != null
                ? tabCompleter
                : executor instanceof TabCompleter completer ? completer : emptySuggestions();
        command.setTabCompleter((sender, cmd, alias, args) -> sender.hasPermission(Permissions.ADMIN)
                ? delegate.onTabComplete(sender, cmd, alias, args)
                : List.of());
        registeredCommands.add(name.toLowerCase());
    }

    private TabCompleter suggestions(java.util.function.Function<String[], java.util.Collection<String>> provider) {
        return new CommandSuggestions(provider);
    }

    private TabCompleter emptySuggestions() {
        return suggestions(args -> List.of());
    }

    private List<String> onlinePlayerNames() {
        return getServer().getOnlinePlayers().stream().map(Player::getName).sorted().toList();
    }

    private List<String> questIds() {
        if (questManager == null) return List.of();
        return questManager.allDefs().stream().map(de.deinname.statsplugin.quests.QuestDefinition::id).sorted().toList();
    }

    private List<String> questNpcIds() {
        if (questNpcManager == null) return List.of();
        return questNpcManager.all().stream()
                .map(de.deinname.statsplugin.quests.npc.QuestNpcDefinition::npcId)
                .sorted()
                .toList();
    }

    private void registerUnavailableCommands() {
        for (String name : getDescription().getCommands().keySet()) {
            if (registeredCommands.contains(name.toLowerCase())) continue;
            registerCommand(name, new UnavailableCommand("its module is disabled"), emptySuggestions());
        }
    }

    private void validateCommandRegistration() {
        for (var entry : getDescription().getCommands().entrySet()) {
            String name = entry.getKey();
            PluginCommand command = getCommand(name);
            if (command == null) {
                getLogger().warning("[Commands] plugin.yml command '/" + name + "' could not be resolved.");
                continue;
            }
            if (!registeredCommands.contains(name.toLowerCase())) {
                getLogger().warning("[Commands] '/" + name + "' has no registered executor.");
            }
            String permission = command.getPermission();
            if (permission == null || permission.isBlank()) {
                getLogger().warning("[Commands] '/" + name + "' has no permission in plugin.yml.");
            } else if (!permission.equals(Permissions.ADMIN)
                    && !permission.startsWith("statsplugin.command.")) {
                getLogger().warning("[Commands] '/" + name + "' uses unexpected permission '" + permission + "'.");
            }
            if (command.getTabCompleter() == null) {
                getLogger().warning("[Commands] '/" + name + "' has no tab completer.");
            }
        }
    }

    private void applyDefaultModuleConfig() {
        getConfig().addDefault("modules.auction-house", true);
        getConfig().addDefault("modules.npc-shop", true);
        getConfig().addDefault("modules.mobs", true);
        getConfig().addDefault("modules.quests", true);
        getConfig().addDefault("modules.lootbags", true);
        getConfig().addDefault("modules.mining", true);
        getConfig().addDefault("modules.foraging", true);
        getConfig().addDefault("debug.performance", false);
        getConfig().addDefault("debug.warn-main-thread-sqlite", true);
        getConfig().addDefault("debug.slow-operation-ms", 50);
        getConfig().addDefault("debug.spawnpoints", false);
        getConfig().addDefault("debug.quests", false);
        getConfig().addDefault("debug.questNpcInteraction", false);
        getConfig().addDefault("debug.questMarkers", false);
        getConfig().addDefault("debug.questRewards", false);
        getConfig().addDefault("debug.questLootbags", false);
        getConfig().addDefault("debug.questRecipes", false);
        getConfig().addDefault("debug.questShops", false);
        getConfig().addDefault("debug.questTeleporters", false);
        getConfig().addDefault("debug.questAreas", false);
        getConfig().addDefault("debug.questActions", false);
        getConfig().addDefault("debug.questObjects", false);
        getConfig().addDefault("debug.miningEvents", false);
        getConfig().addDefault("debug.miningPackets", false);
        getConfig().addDefault("debug.miningEffects", false);
        getConfig().addDefault("debug.gatheringEffects", false);
        getConfig().addDefault("debug.miningCracks", false);
        getConfig().addDefault("debug.miningProtection", false);
        getConfig().addDefault("debug.miningMatch", true);
        getConfig().addDefault("debug.miningSessions", false);
        getConfig().addDefault("debug.miningFinalize", false);
        getConfig().addDefault("debug.foragingSessions", false);
        getConfig().addDefault("debug.foragingPackets", false);
        getConfig().addDefault("debug.foragingTreeDetection", false);
        getConfig().addDefault("debug.foragingCracks", false);
        getConfig().addDefault("debug.foragingFinalize", false);
        getConfig().addDefault("gatheringEffects.enabled", true);
        getConfig().addDefault("gatheringEffects.refreshTicks", 20);
        getConfig().addDefault("gatheringEffects.durationTicks", 60);
        getConfig().addDefault("gatheringEffects.hideParticles", true);
        getConfig().addDefault("gatheringEffects.hideIcon", true);
        getConfig().addDefault("gatheringEffects.ambient", false);
        getConfig().addDefault("gatheringEffects.haste.enabled", true);
        getConfig().addDefault("gatheringEffects.haste.amplifier", 1);
        getConfig().addDefault("gatheringEffects.miningFatigue.enabled", true);
        getConfig().addDefault("gatheringEffects.miningFatigue.amplifier", 0);
        getConfig().addDefault("spawnpoints.only-spawn-in-loaded-chunks", true);
        getConfig().addDefault("spawnpoints.max-spawns-per-tick", 3);
        getConfig().addDefault("spawnpoints.activation-range", 80.0);
        getConfig().addDefault("spawnpoints.vertical-search-range", 3);
        getConfig().addDefault("spawnpoints.max-random-location-attempts", 10);
        getConfig().options().copyDefaults(true);
    }

    private void logPlatformStartup(boolean miningEnabled, boolean foragingEnabled) {
        boolean protocolLibDetected = getServer().getPluginManager().getPlugin("ProtocolLib") != null;
        getLogger().info("[Startup] StatsPlugin enabled");
        getLogger().info("[Startup] server=" + getServer().getName() + " " + getServer().getVersion());
        getLogger().info("[Startup] java=" + System.getProperty("java.version"));
        getLogger().info("[Startup] ProtocolLib detected=" + protocolLibDetected);
        getLogger().info("[Startup] mining enabled=" + miningEnabled);
        getLogger().info("[Startup] foraging enabled=" + foragingEnabled);
    }

    private void logModuleState(boolean auction, boolean npcShop, boolean mobs, boolean quests, boolean lootbags, boolean mining, boolean foraging) {
        getLogger().info("[Modules] auction-house=" + auction
                + ", npc-shop=" + npcShop
                + ", mobs=" + mobs
                + ", quests=" + quests
                + ", lootbags=" + lootbags
                + ", mining=" + mining
                + ", foraging=" + foraging);
        getLogger().info("[Debug] performance=" + getConfig().getBoolean("debug.performance", false)
                + ", warn-main-thread-sqlite=" + getConfig().getBoolean("debug.warn-main-thread-sqlite", true)
                + ", slow-operation-ms=" + getConfig().getLong("debug.slow-operation-ms", 50L));
    }

    private void logStartupSummary(boolean auction, boolean mobs, boolean quests, boolean lootbags, boolean mining) {
        int taskCount = 1; // HUD task
        taskCount += 1; // autosave task
        if (auction) taskCount += 1;
        if (mobs) taskCount += 4;

        int spawnpoints = mobSpawnStore == null ? 0 : mobSpawnStore.all().size();
        getLogger().info("[Startup] spawnpointsLoaded=" + spawnpoints
                + ", auctionHouse=" + auction
                + ", quests=" + quests
                + ", lootbags=" + lootbags
                + ", mining=" + mining
                + ", scheduledTasksApprox=" + taskCount);
    }

    private void createDungeonWorld() {
        String worldName = "dungeons_world";

        if (getServer().getWorld(worldName) != null) {
            getLogger().info("[Dungeons] Welt '" + worldName + "' existiert bereits.");
            return;
        }

        getLogger().info("[Dungeons] Erstelle Void-Welt '" + worldName + "'...");

        org.bukkit.WorldCreator creator = new org.bukkit.WorldCreator(worldName);
        creator.environment(org.bukkit.World.Environment.NORMAL);
        creator.generator(new de.deinname.statsplugin.world.VoidChunkGenerator());
        creator.generateStructures(false);

        org.bukkit.World world = creator.createWorld();
        if (world != null) {
            world.setSpawnLocation(0, 64, 0);
            getLogger().info("[Dungeons] Welt '" + worldName + "' erstellt.");
        } else {
            getLogger().warning("[Dungeons] Konnte Welt '" + worldName + "' nicht erstellen!");
        }
    }




}







