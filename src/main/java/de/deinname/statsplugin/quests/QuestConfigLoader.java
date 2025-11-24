package de.deinname.statsplugin.quests;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import de.deinname.statsplugin.mobs.CustomMobType;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class QuestConfigLoader {
    private final JavaPlugin plugin;
    private final File file;

    public QuestConfigLoader(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "quests.yml");
    }

    public void ensureDefaultFile() {
        if (!file.exists()) {
            plugin.saveResource("quests.yml", false);
        }
    }

    public void loadDefinitions(QuestManager manager) {
        ensureDefaultFile();
        manager.clearConfigDefinitions();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection quests = yaml.getConfigurationSection("quests");
        if (quests == null) return;

        for (String questId : quests.getKeys(false)) {
            ConfigurationSection section = quests.getConfigurationSection(questId);
            if (section == null) continue;
            Object repeatableValue = section.get("repeatable");
            if (repeatableValue == null) {
                plugin.getLogger().warning("[Quests] Quest " + questId + " is missing repeatable; defaulting to false.");
            } else if (!(repeatableValue instanceof Boolean)) {
                plugin.getLogger().warning("[Quests] Quest " + questId + " has invalid repeatable value: " + repeatableValue);
            }

            ConfigQuestDefinition definition = new ConfigQuestDefinition(
                    questId,
                    section.getString("name", questId),
                    section.getStringList("description"),
                    section.getString("startNpc"),
                    section.getString("endNpc"),
                    section.getBoolean("repeatable", false),
                    section.getBoolean("autoTrackOnAccept", true),
                    loadRequiredLevel(section),
                    loadRequirements(section),
                    loadObjectives(section),
                    loadStages(section),
                    loadStartTriggers(section),
                    loadRewards(section.getConfigurationSection("rewards"))
            );
            manager.register(definition);
            validateQuest(definition, loadNpcIds(yaml));
        }
    }

    private QuestRequirements loadRequirements(ConfigurationSection questSection) {
        ConfigurationSection requirements = questSection.getConfigurationSection("requirements");
        int requiredLevel = loadRequiredLevel(questSection);
        List<String> completedQuests = requirements == null
                ? List.of()
                : requirements.getStringList("completedQuests");
        return new QuestRequirements(requiredLevel, completedQuests);
    }

    private int loadRequiredLevel(ConfigurationSection questSection) {
        int rootLevel = questSection.getInt("requiredLevel", 1);
        ConfigurationSection requirements = questSection.getConfigurationSection("requirements");
        int nestedLevel = requirements == null ? rootLevel : requirements.getInt("requiredLevel", rootLevel);
        if (rootLevel < 0 || nestedLevel < 0) {
            plugin.getLogger().warning("[Quests] Quest " + questSection.getName()
                    + " has negative requiredLevel; using level 1.");
        }
        if (requirements != null && questSection.contains("requiredLevel")
                && requirements.contains("requiredLevel") && rootLevel != nestedLevel) {
            plugin.getLogger().warning("[Quests] Quest " + questSection.getName()
                    + " has conflicting root and requirements.requiredLevel; using nested value " + nestedLevel + ".");
        }
        return Math.max(1, nestedLevel);
    }

    public List<QuestItemDropDefinition> loadDrops() {
        ensureDefaultFile();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection drops = yaml.getConfigurationSection("questItemDrops");
        if (drops == null) return List.of();

        List<QuestItemDropDefinition> result = new ArrayList<>();
        for (String questItemId : drops.getKeys(false)) {
            ConfigurationSection section = drops.getConfigurationSection(questItemId);
            if (section == null) continue;
            result.add(new QuestItemDropDefinition(
                    questItemId,
                    section.getStringList("mobIds"),
                    section.getStringList("entityTypes"),
                    section.getDouble("chance", 100.0),
                    section.getBoolean("onlyIfQuestActive", true),
                    section.getString("relatedQuest"),
                    section.getString("objectiveId")
            ));
        }
        validateDrops(result);
        return result;
    }

    private void mergeDefaultDefinitions() {
        try (var in = plugin.getResource("quests.yml")) {
            if (in == null) return;
            YamlConfiguration target = YamlConfiguration.loadConfiguration(file);
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            boolean changed = false;

            changed |= copyMissingSection(defaults, target, "quests");
            changed |= copyMissingSection(defaults, target, "questItemDrops");

            if (changed) target.save(file);
        } catch (Exception ex) {
            plugin.getLogger().warning("[Quests] Could not merge default quest definitions: " + ex.getMessage());
        }
    }

    private boolean copyMissingSection(YamlConfiguration defaults, YamlConfiguration target, String path) {
        ConfigurationSection section = defaults.getConfigurationSection(path);
        if (section == null) return false;

        boolean changed = false;
        for (String key : section.getKeys(false)) {
            String childPath = path + "." + key;
            if (target.contains(childPath)) continue;
            target.set(childPath, defaults.get(childPath));
            changed = true;
        }
        return changed;
    }

    private List<QuestObjectiveDefinition> loadObjectives(ConfigurationSection questSection) {
        List<QuestObjectiveDefinition> result = new ArrayList<>();

        for (Map<?, ?> raw : questSection.getMapList("objectives")) {
            QuestObjectiveDefinition objective = parseObjective(raw, "objective_" + result.size());
            if (objective != null) result.add(objective);
        }
        if (!result.isEmpty()) return result;

        ConfigurationSection section = questSection.getConfigurationSection("objectives");
        if (section == null) return List.of();
        for (String key : section.getKeys(false)) {
            ConfigurationSection obj = section.getConfigurationSection(key);
            if (obj == null) continue;
            QuestObjectiveDefinition objective = parseObjective(obj.getValues(false), key);
            if (objective != null) result.add(objective);
        }
        return result;
    }

    private List<QuestStageDefinition> loadStages(ConfigurationSection questSection) {
        List<QuestStageDefinition> result = new ArrayList<>();
        for (Map<?, ?> rawStage : questSection.getMapList("stages")) {
            String stageId = string(rawStage, "id", null);
            if (stageId == null || stageId.isBlank()) {
                stageId = "stage_" + result.size();
                plugin.getLogger().warning("[Quests] Stage is missing id; using generated id " + stageId);
            }
            List<QuestObjectiveDefinition> objectives = new ArrayList<>();
            Object rawObjectives = rawStage.get("objectives");
            if (rawObjectives instanceof List<?> objectiveList) {
                for (Object value : objectiveList) {
                    if (!(value instanceof Map<?, ?> rawObjective)) continue;
                    QuestObjectiveDefinition objective = parseObjective(rawObjective, "objective_" + objectives.size());
                    if (objective != null) objectives.add(objective);
                }
            }

            List<QuestDialogueLine> dialogue = new ArrayList<>();
            Object rawDialogue = rawStage.get("dialogue");
            if (rawDialogue instanceof List<?> dialogueList) {
                for (Object value : dialogueList) {
                    if (!(value instanceof Map<?, ?> rawLine)) continue;
                    dialogue.add(new QuestDialogueLine(
                            string(rawLine, "speaker", "Quest NPC"),
                            stringList(rawLine.get("text"))
                    ));
                }
            }

            result.add(new QuestStageDefinition(
                    stageId,
                    string(rawStage, "npc", null),
                    dialogue,
                    objectives,
                    string(rawStage, "nextStage", null),
                    bool(rawStage, "complete", false)
            ));
        }
        return result;
    }

    private QuestObjectiveDefinition parseObjective(Map<?, ?> raw, String fallbackId) {
        if (!raw.containsKey("id")) {
            plugin.getLogger().warning("[Quests] Objective is missing id; using generated id " + fallbackId);
        }
        if (!raw.containsKey("type")) {
            plugin.getLogger().warning("[Quests] Objective " + fallbackId + " is missing type.");
        }
        if (!raw.containsKey("amount")) {
            plugin.getLogger().warning("[Quests] Objective " + fallbackId + " is missing amount; defaulting to 1.");
        }
        QuestObjectiveDefinition.Type type;
        String typeText = String.valueOf(raw.containsKey("type") ? raw.get("type") : "KILL_MOB");
        try {
            type = QuestObjectiveDefinition.Type.valueOf(typeText.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("[Quests] Unknown objective type in " + fallbackId + ": " + typeText);
            return null;
        }

        return new QuestObjectiveDefinition(
                string(raw, "id", fallbackId),
                type,
                string(raw, "mobId", null),
                string(raw, "entityType", null),
                string(raw, "questItemId", null),
                string(raw, "npcId", null),
                string(raw, "areaId", null),
                string(raw, "objectId", null),
                string(raw, "templateId", null),
                string(raw, "lootbagId", null),
                string(raw, "recipeId", null),
                string(raw, "shopId", null),
                string(raw, "item", null),
                string(raw, "teleporterId", null),
                string(raw, "resourceId", null),
                strings(raw.get("blocks")),
                bool(raw, "consume", false),
                parseActions(raw.get("onUse"), fallbackId + ".onUse"),
                parseActions(raw.get("onComplete"), fallbackId + ".onComplete"),
                string(raw, "display", null),
                integer(raw, "amount", 1)
        );
    }

    private List<de.deinname.statsplugin.quests.area.QuestAreaAction> parseActions(Object value, String path) {
        if (!(value instanceof List<?> list)) return List.of();
        List<de.deinname.statsplugin.quests.area.QuestAreaAction> actions = new ArrayList<>();
        for (Object entry : list) {
            if (!(entry instanceof Map<?, ?> raw)) continue;
            String typeText = string(raw, "type", "");
            try {
                var type = de.deinname.statsplugin.quests.area.QuestAreaAction.Type.valueOf(
                        typeText.toUpperCase(Locale.ROOT));
                java.util.LinkedHashMap<String, Object> values = new java.util.LinkedHashMap<>();
                raw.forEach((key, actionValue) -> values.put(String.valueOf(key), actionValue));
                actions.add(new de.deinname.statsplugin.quests.area.QuestAreaAction(type, values));
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("[Quests] Invalid action type at " + path + ": " + typeText);
            }
        }
        return actions;
    }

    private List<String> strings(Object value) {
        if (!(value instanceof List<?> list)) return List.of();
        return list.stream().map(String::valueOf).toList();
    }

    private List<QuestStartTrigger> loadStartTriggers(ConfigurationSection questSection) {
        List<QuestStartTrigger> triggers = new ArrayList<>();
        for (Map<?, ?> raw : questSection.getMapList("startTriggers")) {
            String typeText = string(raw, "type", "");
            try {
                QuestStartTrigger.Type type = QuestStartTrigger.Type.valueOf(typeText.toUpperCase(Locale.ROOT));
                String areaId = string(raw, "areaId", null);
                String objectId = string(raw, "objectId", null);
                if (type == QuestStartTrigger.Type.ENTER_AREA && (areaId == null || areaId.isBlank())) {
                    plugin.getLogger().warning("[Quests] Quest " + questSection.getName()
                            + " has start trigger without areaId.");
                    continue;
                }
                if (type == QuestStartTrigger.Type.INTERACT_OBJECT && (objectId == null || objectId.isBlank())) {
                    plugin.getLogger().warning("[Quests] Quest " + questSection.getName()
                            + " has object start trigger without objectId.");
                    continue;
                }
                triggers.add(new QuestStartTrigger(type, areaId, objectId));
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("[Quests] Quest " + questSection.getName()
                        + " has unsupported start trigger type: " + typeText);
            }
        }
        return triggers;
    }

    private QuestRewardDefinition loadRewards(ConfigurationSection section) {
        if (section == null) return QuestRewardDefinition.empty();

        ConfigurationSection currency = section.getConfigurationSection("currency");
        List<QuestRewardDefinition.ItemReward> items = loadItemRewards(section, "items");
        ConfigurationSection choiceSection = section.getConfigurationSection("choiceItems");
        List<QuestRewardDefinition.ItemReward> choiceItems = choiceSection == null
                ? List.of()
                : loadItemRewards(choiceSection, "items");
        int choose = choiceSection == null ? 0 : choiceSection.getInt("choose", 1);
        if (choiceSection != null && choose != 1) {
            plugin.getLogger().warning("[Quests] choiceItems.choose currently supports only 1, found: " + choose);
        }
        if (choiceSection != null && choiceItems.isEmpty()) {
            plugin.getLogger().warning("[Quests] choiceItems is configured but contains no items.");
        }
        if (choiceSection != null && choose > choiceItems.size()) {
            plugin.getLogger().warning("[Quests] choiceItems.choose=" + choose
                    + " exceeds the available choice item count " + choiceItems.size() + ".");
        }

        return new QuestRewardDefinition(
                section.getInt("xp", 0),
                currency == null ? 0 : currency.getLong("bronze", 0),
                currency == null ? 0 : currency.getLong("silver", 0),
                currency == null ? 0 : currency.getLong("gold", 0),
                items,
                new QuestRewardDefinition.ChoiceItems(choiceItems.isEmpty() ? 0 : 1, choiceItems),
                loadTeleporterRewards(section)
        );
    }

    private List<QuestRewardDefinition.TeleporterReward> loadTeleporterRewards(ConfigurationSection section) {
        List<QuestRewardDefinition.TeleporterReward> rewards = new ArrayList<>();
        for (Map<?, ?> raw : section.getMapList("teleporters")) {
            rewards.add(new QuestRewardDefinition.TeleporterReward(
                    string(raw, "teleporterId", null),
                    string(raw, "display", null)));
        }
        return rewards;
    }

    private List<QuestRewardDefinition.ItemReward> loadItemRewards(ConfigurationSection section, String path) {
        List<QuestRewardDefinition.ItemReward> items = new ArrayList<>();
        for (Map<?, ?> raw : section.getMapList(path)) {
            String rewardType = string(raw, "type", "ITEM_TEMPLATE");
            if (!"ITEM_TEMPLATE".equalsIgnoreCase(rewardType)) {
                plugin.getLogger().warning("[Quests] Unsupported reward item type: " + rewardType);
                continue;
            }
            items.add(new QuestRewardDefinition.ItemReward(
                    string(raw, "templateId", null),
                    integer(raw, "amount", 1)
            ));
        }

        ConfigurationSection itemSection = section.getConfigurationSection(path);
        if (items.isEmpty() && itemSection != null) {
            for (String key : itemSection.getKeys(false)) {
                ConfigurationSection item = itemSection.getConfigurationSection(key);
                if (item == null) continue;
                items.add(new QuestRewardDefinition.ItemReward(
                        item.getString("templateId"),
                        item.getInt("amount", 1)
                ));
            }
        }
        return items;
    }

    private String string(Map<?, ?> raw, String key, String fallback) {
        Object value = raw.get(key);
        return value == null ? fallback : String.valueOf(value);
    }

    private int integer(Map<?, ?> raw, String key, int fallback) {
        Object value = raw.get(key);
        if (value instanceof Number number) return number.intValue();
        if (value == null) return fallback;
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private void validateQuest(ConfigQuestDefinition definition, Set<String> npcIds) {
        if (!npcIds.isEmpty() && definition.startNpc() != null && !definition.startNpc().isBlank()
                && !npcIds.contains(definition.startNpc())) {
            plugin.getLogger().warning("[Quests] Quest " + definition.id()
                    + " references unknown startNpc: " + definition.startNpc());
        }
        if (!npcIds.isEmpty() && definition.endNpc() != null && !definition.endNpc().isBlank()
                && !npcIds.contains(definition.endNpc())) {
            plugin.getLogger().warning("[Quests] Quest " + definition.id()
                    + " references unknown endNpc: " + definition.endNpc());
        }
        Set<String> ids = new HashSet<>();
        for (QuestObjectiveDefinition objective : definition.objectives()) {
            if (objective.id() == null || objective.id().isBlank()) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " has objective with missing id.");
            }
            if (!ids.add(objective.id())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " has duplicate objective id: " + objective.id());
            }
            if (objective.amount() <= 0) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective " + objective.id() + " has invalid amount.");
            }
            if (objective.type() == QuestObjectiveDefinition.Type.KILL_MOB && (objective.mobId() == null || objective.mobId().isBlank())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective " + objective.id() + " is missing mobId.");
            } else if (objective.type() == QuestObjectiveDefinition.Type.KILL_MOB && CustomMobType.byId(objective.mobId()) == null) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective " + objective.id()
                        + " references unknown custom mob id: " + objective.mobId());
            }
            if (objective.type() == QuestObjectiveDefinition.Type.KILL_ENTITY && (objective.entityType() == null || objective.entityType().isBlank())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective " + objective.id() + " is missing entityType.");
            }
            if (objective.type() == QuestObjectiveDefinition.Type.COLLECT_ITEM && (objective.questItemId() == null || objective.questItemId().isBlank())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective " + objective.id() + " is missing questItemId.");
            }
            if ((objective.type() == QuestObjectiveDefinition.Type.ENTER_AREA
                    || objective.type() == QuestObjectiveDefinition.Type.EXIT_AREA)
                    && (objective.areaId() == null || objective.areaId().isBlank())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective "
                        + objective.id() + " is missing areaId.");
            }
            if ((objective.type() == QuestObjectiveDefinition.Type.INTERACT_OBJECT
                    || objective.type() == QuestObjectiveDefinition.Type.GATHER_OBJECT)
                    && (objective.objectId() == null || objective.objectId().isBlank())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective "
                        + objective.id() + " is missing objectId.");
            }
            if ((objective.type() == QuestObjectiveDefinition.Type.EQUIP_ITEM
                    || objective.type() == QuestObjectiveDefinition.Type.USE_ITEM
                    || objective.type() == QuestObjectiveDefinition.Type.HAVE_ITEM
                    || objective.type() == QuestObjectiveDefinition.Type.DELIVER_ITEM)
                    && blank(objective.templateId()) && blank(objective.questItemId())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective "
                        + objective.id() + " requires templateId or questItemId.");
            }
            if (objective.templateId() != null
                    && plugin.getConfig().getItemStack("saved-items." + objective.templateId()) == null) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective "
                        + objective.id() + " references unknown templateId: " + objective.templateId());
            }
            if (objective.type() == QuestObjectiveDefinition.Type.DELIVER_ITEM && blank(objective.npcId())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective "
                        + objective.id() + " DELIVER_ITEM is missing npcId.");
            }
            if (objective.type() == QuestObjectiveDefinition.Type.MINE_RESOURCE) {
                if (blank(objective.resourceId())) {
                    plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective "
                            + objective.id() + " MINE_RESOURCE is missing resourceId.");
                } else {
                    YamlConfiguration mining = YamlConfiguration.loadConfiguration(
                            new File(plugin.getDataFolder(), "mining.yml"));
                    if (!mining.contains("mining.resources." + objective.resourceId())) {
                        plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective "
                                + objective.id() + " references unknown mining resource: " + objective.resourceId());
                    }
                }
            }
            if (objective.type() == QuestObjectiveDefinition.Type.MINE_BLOCK) {
                if (objective.blocks().isEmpty()) {
                    plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective "
                            + objective.id() + " MINE_BLOCK has no blocks.");
                }
                for (String block : objective.blocks()) {
                    if (Material.matchMaterial(block) == null) {
                        plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective "
                                + objective.id() + " has invalid block material: " + block);
                    }
                }
            }
            String stageId = definition.stages().stream()
                    .filter(stage -> stage.objectives().stream().anyMatch(candidate -> candidate == objective))
                    .map(QuestStageDefinition::id)
                    .findFirst()
                    .orElse("main");
            validateIntegrationObjective(definition.id(), stageId, objective);
            validateIntegrationActions(definition.id(), stageId, objective);
        }
        for (QuestRewardDefinition.ItemReward reward : definition.rewards().items()) {
            if (reward.templateId() == null || reward.templateId().isBlank()) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " has item reward without templateId.");
            } else if (plugin.getConfig().getItemStack("saved-items." + reward.templateId()) == null) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " references unknown item template: " + reward.templateId());
            }
        }
        for (QuestRewardDefinition.ItemReward reward : definition.rewards().choiceItems().items()) {
            if (reward.templateId() == null || reward.templateId().isBlank()) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " has choice reward without templateId.");
            } else if (plugin.getConfig().getItemStack("saved-items." + reward.templateId()) == null) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id()
                        + " references unknown choice reward template: " + reward.templateId());
            }
        }
        YamlConfiguration teleporters = YamlConfiguration.loadConfiguration(
                new File(plugin.getDataFolder(), "teleporters.yml"));
        for (QuestRewardDefinition.TeleporterReward reward : definition.rewards().teleporters()) {
            if (blank(reward.teleporterId()) || !teleporters.contains("teleporters." + reward.teleporterId())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id()
                        + " references unknown teleporter reward: " + reward.teleporterId());
            }
        }
        for (String requiredQuestId : definition.requirements().completedQuests()) {
            if (requiredQuestId == null || requiredQuestId.isBlank()) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id()
                        + " has a blank completedQuests requirement.");
            } else {
                YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
                if (!yaml.contains("quests." + requiredQuestId)) {
                    plugin.getLogger().warning("[Quests] Quest " + definition.id()
                            + " requires unknown quest id: " + requiredQuestId);
                }
            }
        }

        Set<String> stageIds = new HashSet<>();
        for (QuestStageDefinition stage : definition.stages()) {
            if (stage.id() == null || stage.id().isBlank()) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " has stage with missing id.");
                continue;
            }
            if (!stageIds.add(stage.id())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " has duplicate stage id: " + stage.id());
            }
            if (!npcIds.isEmpty() && stage.npcId() != null && !stage.npcId().isBlank() && !npcIds.contains(stage.npcId())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " stage " + stage.id()
                        + " references unknown npc id: " + stage.npcId());
            }
            if ((stage.nextStage() == null || stage.nextStage().isBlank()) && !stage.complete()) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " stage " + stage.id()
                        + " has neither nextStage nor complete: true.");
            }
        }
        for (QuestStageDefinition stage : definition.stages()) {
            if (stage.nextStage() != null && !stage.nextStage().isBlank() && !stageIds.contains(stage.nextStage())) {
                plugin.getLogger().warning("[Quests] Quest " + definition.id() + " stage " + stage.id()
                        + " has invalid nextStage: " + stage.nextStage());
            }
        }
    }

    private void validateDrops(List<QuestItemDropDefinition> drops) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (QuestItemDropDefinition drop : drops) {
            if (drop.questItemId() == null || drop.questItemId().isBlank()) {
                plugin.getLogger().warning("[Quests] Quest drop has invalid questItemId.");
            }
            if (drop.relatedQuest() != null && !yaml.contains("quests." + drop.relatedQuest())) {
                plugin.getLogger().warning("[Quests] Quest drop " + drop.questItemId() + " references unknown relatedQuest: " + drop.relatedQuest());
            }
            if (drop.relatedQuest() != null && drop.objectiveId() != null && !hasObjective(yaml, drop.relatedQuest(), drop.objectiveId())) {
                plugin.getLogger().warning("[Quests] Quest drop " + drop.questItemId() + " references unknown objectiveId: " + drop.objectiveId());
            }
            if (drop.mobIds().isEmpty() && drop.entityTypes().isEmpty()) {
                plugin.getLogger().warning("[Quests] Quest drop " + drop.questItemId() + " has no mobIds/entityTypes.");
            }
            for (String mobId : drop.mobIds()) {
                if (CustomMobType.byId(mobId) == null) {
                    plugin.getLogger().warning("[Quests] Quest drop " + drop.questItemId()
                            + " references unknown custom mob id: " + mobId);
                }
            }
        }
    }

    private void validateIntegrationObjective(String questId, String stageId, QuestObjectiveDefinition objective) {
        String prefix = "[Quests] Quest " + questId + " stage " + stageId
                + " objective " + objective.id() + " ";
        switch (objective.type()) {
            case OPEN_LOOTBAG -> validateId(prefix, "lootbagId", objective.lootbagId(),
                    "loot.yml", "lootbags.bags.");
            case CRAFT_RECIPE -> validateId(prefix, "recipeId", objective.recipeId(),
                    "recipes.yml", "recipes.");
            case OPEN_SHOP -> validateId(prefix, "shopId", objective.shopId(),
                    "shops.yml", "shops.");
            case BUY_FROM_SHOP, SELL_TO_SHOP -> {
                validateId(prefix, "shopId", objective.shopId(), "shops.yml", "shops.");
                if (blank(objective.templateId()) && blank(objective.item())) {
                    plugin.getLogger().warning(prefix + "requires item or templateId.");
                }
                if (!blank(objective.item()) && org.bukkit.Material.matchMaterial(objective.item()) == null) {
                    plugin.getLogger().warning(prefix + "has invalid item material: " + objective.item());
                }
            }
            case UNLOCK_TELEPORTER, USE_TELEPORTER -> validateId(prefix, "teleporterId",
                    objective.teleporterId(), "teleporters.yml", "teleporters.");
            default -> {
            }
        }
    }

    private void validateIntegrationActions(String questId, String stageId,
                                            QuestObjectiveDefinition objective) {
        List<de.deinname.statsplugin.quests.area.QuestAreaAction> actions = new ArrayList<>();
        actions.addAll(objective.onUse());
        actions.addAll(objective.onComplete());
        for (var action : actions) {
            String prefix = "[Quests] Quest " + questId + " stage " + stageId
                    + " objective " + objective.id()
                    + " action " + action.type() + " ";
            switch (action.type()) {
                case GIVE_LOOTBAG -> validateActionId(prefix, action, "lootbagId",
                        "loot.yml", "lootbags.bags.");
                case OPEN_SHOP -> validateActionId(prefix, action, "shopId",
                        "shops.yml", "shops.");
                case UNLOCK_TELEPORTER -> validateActionId(prefix, action, "teleporterId",
                        "teleporters.yml", "teleporters.");
                default -> {
                }
            }
        }
    }

    private void validateActionId(String prefix,
                                  de.deinname.statsplugin.quests.area.QuestAreaAction action,
                                  String key, String fileName, String pathPrefix) {
        Object value = action.values().get(key);
        validateId(prefix, key, value == null ? null : String.valueOf(value), fileName, pathPrefix);
    }

    private void validateId(String prefix, String field, String id, String fileName, String pathPrefix) {
        if (blank(id)) {
            plugin.getLogger().warning(prefix + "is missing " + field + ".");
            return;
        }
        File referencedFile = new File(plugin.getDataFolder(), fileName);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(referencedFile);
        if (!yaml.contains(pathPrefix + id)) {
            plugin.getLogger().warning(prefix + "references unknown " + field + ": " + id);
        }
    }

    private boolean hasObjective(YamlConfiguration yaml, String questId, String objectiveId) {
        for (Map<?, ?> raw : yaml.getMapList("quests." + questId + ".objectives")) {
            Object id = raw.get("id");
            if (id != null && objectiveId.equalsIgnoreCase(String.valueOf(id))) return true;
        }
        for (Map<?, ?> stage : yaml.getMapList("quests." + questId + ".stages")) {
            Object objectives = stage.get("objectives");
            if (!(objectives instanceof List<?> objectiveList)) continue;
            for (Object value : objectiveList) {
                if (!(value instanceof Map<?, ?> objective)) continue;
                Object id = objective.get("id");
                if (id != null && objectiveId.equalsIgnoreCase(String.valueOf(id))) return true;
            }
        }
        ConfigurationSection section = yaml.getConfigurationSection("quests." + questId + ".objectives");
        return section != null && section.contains(objectiveId);
    }

    private Set<String> loadNpcIds(YamlConfiguration yaml) {
        ConfigurationSection section = yaml.getConfigurationSection("npcs");
        return section == null ? Set.of() : section.getKeys(false);
    }

    private List<String> stringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        if (value == null) return List.of();
        return List.of(String.valueOf(value));
    }

    private boolean bool(Map<?, ?> raw, String key, boolean fallback) {
        Object value = raw.get(key);
        if (value instanceof Boolean bool) return bool;
        if (value == null) return fallback;
        return Boolean.parseBoolean(String.valueOf(value));
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
