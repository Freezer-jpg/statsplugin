package de.deinname.statsplugin.quests.npc;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.quests.QuestAvailability;
import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestDialogueLine;
import de.deinname.statsplugin.quests.QuestItemService;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestObjectiveDefinition;
import de.deinname.statsplugin.quests.QuestStageDefinition;
import de.deinname.statsplugin.quests.gui.RewardGui;
import de.deinname.statsplugin.quests.item.QuestItemObjectiveService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class QuestNpcListener implements Listener {
    private final JavaPlugin plugin;
    private final QuestNpcManager npc;
    private final QuestManager quests;
    private final RewardGui rewardGui;
    private final QuestItemService questItems;
    private final QuestItemObjectiveService itemObjectives;

    public QuestNpcListener(JavaPlugin plugin, QuestNpcManager npc, QuestManager quests, RewardGui rewardGui) {
        this(plugin, npc, quests, rewardGui, null, null, null);
    }

    public QuestNpcListener(JavaPlugin plugin, QuestNpcManager npc, QuestManager quests, RewardGui rewardGui,
                            StatsManager statsManager, CurrencyManager currencyManager,
                            QuestItemObjectiveService itemObjectives) {
        this.plugin = plugin;
        this.npc = npc;
        this.quests = quests;
        this.rewardGui = rewardGui;
        this.questItems = new QuestItemService(plugin);
        this.itemObjectives = itemObjectives;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRightClick(PlayerInteractEntityEvent event) {
        Entity clicked = event.getRightClicked();
        String physicalNpcId = clicked.getPersistentDataContainer().get(npc.KEY_NPC_ID, PersistentDataType.STRING);
        String legacyQuestId = clicked.getPersistentDataContainer().get(npc.KEY_QUEST_ID, PersistentDataType.STRING);
        if (blank(physicalNpcId) && blank(legacyQuestId)) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!player.canSee(clicked)) return;

        String logicalNpcId = blank(physicalNpcId) ? null : npc.logicalNpc(physicalNpcId);
        debugInteraction("clicked physicalNpc=" + physicalNpcId + " logicalNpc=" + logicalNpcId
                + " player=" + player.getName());
        debugInteraction("activeQuests=" + quests.allDefs().stream()
                .filter(definition -> quests.isActive(player.getUniqueId(), definition.id()))
                .map(QuestDefinition::id)
                .toList());

        InteractionResult objectiveResult = processCurrentObjectives(player, physicalNpcId, logicalNpcId);
        if (objectiveResult.matched()) {
            debugInteraction("generic no-quest suppressed=true progressed=" + objectiveResult.progressed());
            if (objectiveResult.readyQuestId() != null) {
                rewardGui.open(player, objectiveResult.readyQuestId());
            }
            return;
        }

        QuestDefinition activeQuest = resolveRelatedActiveQuest(player, physicalNpcId, legacyQuestId);
        if (activeQuest != null) {
            showActiveQuestStatus(player, activeQuest);
            debugInteraction("generic no-quest suppressed=true reason=related active quest");
            return;
        }

        QuestDefinition claimable = resolveClaimableQuest(player, physicalNpcId, legacyQuestId);
        if (claimable != null) {
            rewardGui.open(player, claimable.id());
            debugInteraction("generic no-quest suppressed=true reason=claimable quest");
            return;
        }

        QuestDefinition availableQuest = resolveAvailableQuest(player, physicalNpcId, legacyQuestId);
        if (availableQuest != null) {
            sendOffer(player, availableQuest);
            return;
        }

        debugInteraction("generic no-quest suppressed=false");
        player.sendMessage("§7This NPC has no quest for you right now.");
    }

    private InteractionResult processCurrentObjectives(Player player, String physicalNpcId, String logicalNpcId) {
        if (itemObjectives != null) {
            QuestItemObjectiveService.DeliveryResult delivery =
                    itemObjectives.deliver(player, physicalNpcId, logicalNpcId);
            debugInteraction("delivery matched=" + delivery.matched() + " enough=" + delivery.hasEnoughItems()
                    + " available=" + delivery.available() + " required=" + delivery.required()
                    + " progressed=" + delivery.progressed());
            if (delivery.matched()) {
                if (!delivery.hasEnoughItems()) {
                    player.sendMessage("§eYou need " + delivery.required() + " " + delivery.itemName() + ".");
                } else if (delivery.progressed()) {
                    player.sendMessage("§eQuest updated.");
                }
                return new InteractionResult(true, delivery.progressed(),
                        findReadyQuestAtNpc(player, physicalNpcId));
            }
        }

        boolean matched = false;
        boolean progressed = false;
        String readyQuestId = null;
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), definition.id());
            if (stage == null) continue;
            debugInteraction("checking quest=" + definition.id() + " stage=" + stage.id());

            boolean questMatched = false;
            for (QuestObjectiveDefinition objective : stage.objectives()) {
                boolean npcMatches = npc.matchesNpc(objective.npcId(), physicalNpcId);
                debugInteraction("objective=" + objective.id() + " type=" + objective.type()
                        + " objectiveNpc=" + objective.npcId() + " npcMatched=" + npcMatches);
                if (objective.type() != QuestObjectiveDefinition.Type.TALK_TO_NPC || !npcMatches) continue;
                matched = true;
                questMatched = true;
                int before = quests.getObjectiveAmount(player.getUniqueId(), definition.id(), objective.id());
                if (before < objective.requiredAmount()
                        && quests.incrementObjective(player.getUniqueId(), definition.id(), objective.id(),
                        1, objective.requiredAmount())) {
                    progressed = true;
                }
            }
            if (!questMatched) continue;

            sendDialogue(player, stage);
            quests.checkStageCompletionAndAdvance(player, definition.id(), questItems);
            if (quests.isReadyToClaim(player.getUniqueId(), definition.id())) {
                readyQuestId = definition.id();
            } else if (progressed) {
                player.sendMessage("§eQuest updated: §f" + definition.title());
            }
        }
        return new InteractionResult(matched, progressed, readyQuestId);
    }

    private QuestDefinition resolveRelatedActiveQuest(Player player, String physicalNpcId, String legacyQuestId) {
        if (!blank(legacyQuestId)) {
            QuestDefinition direct = quests.def(legacyQuestId);
            if (direct != null && quests.isActive(player.getUniqueId(), direct.id())) return direct;
        }
        if (blank(physicalNpcId)) return null;
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), definition.id());
            if (stage != null && npc.matchesNpc(stage.npcId(), physicalNpcId)) return definition;
        }
        return null;
    }

    private QuestDefinition resolveClaimableQuest(Player player, String physicalNpcId, String legacyQuestId) {
        if (!blank(legacyQuestId) && quests.isReadyToClaim(player.getUniqueId(), legacyQuestId)) {
            return quests.def(legacyQuestId);
        }
        if (blank(physicalNpcId)) return null;
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isReadyToClaim(player.getUniqueId(), definition.id())) continue;
            if (npc.matchesNpc(definition.endNpc(), physicalNpcId)) return definition;
            QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), definition.id());
            if (stage != null && npc.matchesNpc(stage.npcId(), physicalNpcId)) return definition;
        }
        return null;
    }

    private String findReadyQuestAtNpc(Player player, String physicalNpcId) {
        QuestDefinition definition = resolveClaimableQuest(player, physicalNpcId, null);
        return definition == null ? null : definition.id();
    }

    private QuestDefinition resolveAvailableQuest(Player player, String physicalNpcId, String legacyQuestId) {
        if (!blank(legacyQuestId)) {
            QuestDefinition direct = quests.def(legacyQuestId);
            if (canOffer(player, direct)) return direct;
        }
        if (blank(physicalNpcId)) return null;
        for (QuestDefinition definition : quests.allDefs()) {
            QuestStageDefinition firstStage = definition.stages().isEmpty() ? null : definition.stages().get(0);
            boolean startsHere = npc.matchesNpc(definition.startNpc(), physicalNpcId)
                    || (firstStage != null && npc.matchesNpc(firstStage.npcId(), physicalNpcId));
            if (startsHere && canOffer(player, definition)) return definition;
        }
        return null;
    }

    private boolean canOffer(Player player, QuestDefinition definition) {
        return definition != null && quests.checkAvailability(player, definition).available();
    }

    private void showActiveQuestStatus(Player player, QuestDefinition definition) {
        QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), definition.id());
        if (stage == null) return;
        sendDialogue(player, stage);
        player.sendMessage("§aQuest: §f" + definition.title());
        for (QuestObjectiveDefinition objective : stage.objectives()) {
            int current = quests.getDisplayObjectiveAmount(player, definition.id(), objective);
            player.sendMessage("§7" + objective.displayName() + ": §f" + current + "/" + objective.requiredAmount());
        }
    }

    private void sendOffer(Player player, QuestDefinition definition) {
        player.sendMessage("§eQuest: §f" + definition.title());
        player.sendMessage("§7" + definition.description());
        QuestStageDefinition firstStage = definition.stages().isEmpty() ? null : definition.stages().get(0);
        if (firstStage != null) sendDialogue(player, firstStage);
        Component accept = Component.text("§a[ACCEPT]")
                .clickEvent(ClickEvent.runCommand("/quest accept " + definition.id()));
        Component decline = Component.text(" §c[DECLINE]")
                .clickEvent(ClickEvent.runCommand("/quest decline " + definition.id()));
        player.sendMessage(accept.append(decline));
    }

    private void sendDialogue(Player player, QuestStageDefinition stage) {
        for (QuestDialogueLine line : stage.dialogue()) {
            String speaker = blank(line.speaker()) ? "Quest NPC" : line.speaker();
            for (String text : line.text()) player.sendMessage("§a[" + speaker + "] §7" + text);
        }
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private void debugInteraction(String message) {
        if (plugin.getConfig().getBoolean("debug.questNpcInteraction", false)) {
            plugin.getLogger().info("[QuestNpcInteraction] " + message);
        }
    }

    private record InteractionResult(boolean matched, boolean progressed, String readyQuestId) {}
}
