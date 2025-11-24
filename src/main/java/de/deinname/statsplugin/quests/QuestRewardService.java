package de.deinname.statsplugin.quests;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.npcshop.ConfigTemplateItemProvider;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import de.deinname.statsplugin.teleporters.TeleporterAccessService;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class QuestRewardService {

    private final JavaPlugin plugin;
    private final QuestManager quests;
    private final StatsManager statsManager;
    private final CurrencyManager currencyManager;
    private final ConfigTemplateItemProvider templates;
    private TeleporterAccessService teleporters;

    public QuestRewardService(JavaPlugin plugin, QuestManager quests, StatsManager statsManager,
                              CurrencyManager currencyManager) {
        this.plugin = plugin;
        this.quests = quests;
        this.statsManager = statsManager;
        this.currencyManager = currencyManager;
        this.templates = new ConfigTemplateItemProvider(plugin);
    }

    public void setTeleporterAccess(TeleporterAccessService teleporters) {
        this.teleporters = teleporters;
    }

    public ClaimResult claim(Player player, String questId, int selectedChoice) {
        QuestDefinition definition = quests.def(questId);
        if (definition == null) return ClaimResult.failed("Unknown quest.");
        debugReward("claim requested quest=" + questId + " player=" + player.getName()
                + " readyToClaim=" + quests.isReadyToClaim(player.getUniqueId(), questId)
                + " objectiveItemsChecked=false selectedChoice=" + selectedChoice);
        if (!quests.isReadyToClaim(player.getUniqueId(), questId)) {
            return ClaimResult.failed("This quest is not ready to claim.");
        }
        QuestRewardDefinition rewards = definition.rewards();
        if (rewards.choiceItems().required()
                && (selectedChoice < 0 || selectedChoice >= rewards.choiceItems().items().size())) {
            debugReward("claim blocked quest=" + questId + " reason=choice not selected");
            return ClaimResult.failed("Choose a reward first.");
        }
        if (!rewards.teleporters().isEmpty() && teleporters == null) {
            return ClaimResult.failed("Teleporter reward service is unavailable.");
        }
        for (QuestRewardDefinition.TeleporterReward reward : rewards.teleporters()) {
            TeleporterAccessService.Result result = teleporters.canUnlock(
                    player, reward.teleporterId(), TeleporterAccessService.Method.QUEST);
            if (!result.success()) {
                return ClaimResult.failed("Could not unlock teleporter: " + reward.teleporterId());
            }
        }
        for (QuestRewardDefinition.ItemReward reward : rewards.items()) {
            if (resolveTemplate(reward.templateId(), questId) == null) {
                debugReward("claim blocked quest=" + questId + " missingTemplate=" + reward.templateId());
                return ClaimResult.failed("Reward template missing: " + reward.templateId());
            }
        }
        ItemStack selectedChoiceItem = null;
        QuestRewardDefinition.ItemReward selectedChoiceReward = null;
        if (rewards.choiceItems().required()) {
            selectedChoiceReward = rewards.choiceItems().items().get(selectedChoice);
            selectedChoiceItem = resolveTemplate(selectedChoiceReward.templateId(), questId);
            if (selectedChoiceItem == null) {
                debugReward("claim blocked quest=" + questId + " missingChoiceTemplate="
                        + selectedChoiceReward.templateId());
                return ClaimResult.failed("Reward template missing: " + selectedChoiceReward.templateId());
            }
        }

        List<String> summary = new ArrayList<>();

        if (rewards.xp() > 0) {
            statsManager.getLevel(player).addXP(rewards.xp());
            summary.add(rewards.xp() + " XP");
        }
        if (rewards.totalBronze() > 0) {
            currencyManager.addBronze(player, rewards.totalBronze());
            appendCurrencySummary(summary, rewards);
        }

        for (QuestRewardDefinition.ItemReward reward : rewards.items()) {
            ItemStack item = resolveTemplate(reward.templateId(), questId);
            if (item == null) {
                continue;
            }

            giveItemAmount(player, item, reward.safeAmount());
            summary.add(displayName(item) + " x" + reward.safeAmount());
        }
        if (rewards.choiceItems().required()) {
            giveItemAmount(player, selectedChoiceItem, selectedChoiceReward.safeAmount());
            summary.add(displayName(selectedChoiceItem) + " x" + selectedChoiceReward.safeAmount());
            debugChoice("claimed quest=" + questId + " template=" + selectedChoiceReward.templateId()
                    + " player=" + player.getName());
        }
        for (QuestRewardDefinition.TeleporterReward reward : rewards.teleporters()) {
            TeleporterAccessService.Result result = teleporters.unlock(
                    player, reward.teleporterId(), TeleporterAccessService.Method.QUEST);
            if (!result.success()) {
                return ClaimResult.failed("Could not unlock teleporter: " + reward.teleporterId());
            }
            summary.add((reward.display() == null || reward.display().isBlank()
                    ? readableName(reward.teleporterId()) : reward.display()) + " unlocked");
        }

        quests.complete(player.getUniqueId(), questId);
        debug("reward claimed quest=" + questId + " player=" + player.getName());
        debugReward("claim complete quest=" + questId + " objectiveItemsChecked=false");
        return new ClaimResult(true, definition.title(), summary, null);
    }

    public List<ItemStack> previewItems(String questId) {
        QuestDefinition definition = quests.def(questId);
        if (definition == null) return List.of();

        List<ItemStack> result = new ArrayList<>();
        for (QuestRewardDefinition.ItemReward reward : definition.rewards().items()) {
            ItemStack item = resolveTemplate(reward.templateId(), questId);
            if (item != null) {
                result.add(createPreviewItem(item, reward.safeAmount()));
            }
        }
        return result;
    }

    public List<ItemStack> choicePreviewItems(String questId, int selectedChoice) {
        QuestDefinition definition = quests.def(questId);
        if (definition == null) return List.of();

        List<ItemStack> result = new ArrayList<>();
        List<QuestRewardDefinition.ItemReward> choices = definition.rewards().choiceItems().items();
        for (int index = 0; index < choices.size(); index++) {
            QuestRewardDefinition.ItemReward reward = choices.get(index);
            ItemStack item = resolveTemplate(reward.templateId(), questId);
            if (item != null) {
                ItemStack preview = createPreviewItem(item, reward.safeAmount());
                ItemMeta meta = preview.getItemMeta();
                if (meta != null) {
                    List<String> lore = new ArrayList<>(meta.getLore() == null ? List.of() : meta.getLore());
                    lore.add("");
                    lore.add(index == selectedChoice ? "§aSelected" : "§eClick to select");
                    meta.setLore(lore);
                    if (index == selectedChoice) {
                        meta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true);
                        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
                    }
                    preview.setItemMeta(meta);
                }
                result.add(preview);
            }
        }
        return result;
    }

    public void logChoiceSelection(Player player, String questId, int selectedChoice) {
        QuestDefinition definition = quests.def(questId);
        if (definition == null || selectedChoice < 0
                || selectedChoice >= definition.rewards().choiceItems().items().size()) {
            return;
        }
        QuestRewardDefinition.ItemReward reward = definition.rewards().choiceItems().items().get(selectedChoice);
        debugChoice("selected quest=" + questId + " template=" + reward.templateId()
                + " player=" + player.getName());
    }

    public List<String> claimButtonLore(String questId) {
        QuestDefinition definition = quests.def(questId);
        if (definition == null) {
            return List.of("§7Rewards:", "§7None", "", "§eClick to claim!");
        }

        QuestRewardDefinition rewards = definition.rewards();
        List<String> lore = new ArrayList<>();
        lore.add("§7Rewards:");
        if (rewards.xp() > 0) lore.add("§a+" + rewards.xp() + " XP");
        if (rewards.totalBronze() > 0) lore.add("§f" + formatCurrency(rewards.totalBronze()));

        for (QuestRewardDefinition.ItemReward reward : rewards.items()) {
            ItemStack item = resolveTemplate(reward.templateId(), questId);
            String name = item == null ? readableName(reward.templateId()) : displayName(item);
            lore.add("§f" + name + " x" + reward.safeAmount());
        }
        if (rewards.choiceItems().required()) lore.add("§eChoose 1 item reward");

        if (lore.size() == 1) lore.add("§7None");
        lore.add("");
        lore.add("§eClick to claim!");
        return lore;
    }

    public String formatCurrency(long totalBronze) {
        return currencyManager.formatter().legacy(totalBronze);
    }

    private ItemStack resolveTemplate(String templateId, String questId) {
        if (templateId == null || templateId.isBlank()) {
            plugin.getLogger().warning("[Quests] Quest " + questId + " has reward item without templateId.");
            return null;
        }
        if (plugin.getConfig().getItemStack("saved-items." + templateId) == null) {
            plugin.getLogger().warning("[Quests] Unknown item template reward '" + templateId + "' for quest " + questId);
            debug("template resolution failed template=" + templateId + " quest=" + questId);
            return null;
        }

        ItemStack item = templates.create(templateId, 1);
        if (item == null || item.getType().isAir()) {
            plugin.getLogger().warning("[Quests] Failed to create item template '" + templateId + "' for quest " + questId);
            return null;
        }
        item.setAmount(1);
        debug("template resolved template=" + templateId + " quest=" + questId);
        return item;
    }

    private ItemStack createPreviewItem(ItemStack base, int amount) {
        ItemStack preview = base.clone();
        preview.setAmount(1);

        ItemMeta meta = preview.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§f" + displayName(base) + " §7x" + amount);
            meta.setLore(List.of(
                    "§7Reward Item",
                    "§7Amount: §fx" + amount,
                    "",
                    "§eClick the claim button to receive it."
            ));
            preview.setItemMeta(meta);
        }
        return preview;
    }

    private void giveItemAmount(Player player, ItemStack base, int amount) {
        int remaining = amount;
        int maxStackSize = Math.max(1, base.getMaxStackSize());

        while (remaining > 0) {
            ItemStack stack = base.clone();
            stack.setAmount(Math.min(maxStackSize, remaining));
            remaining -= stack.getAmount();

            player.getInventory().addItem(stack).values().forEach(leftover ->
                    player.getWorld().dropItemNaturally(player.getLocation(), leftover));
        }
    }

    private void appendCurrencySummary(List<String> summary, QuestRewardDefinition rewards) {
        if (rewards.gold() > 0) summary.add(rewards.gold() + " Gold");
        if (rewards.silver() > 0) summary.add(rewards.silver() + " Silver");
        if (rewards.bronze() > 0) summary.add(rewards.bronze() + " Bronze");
    }

    private String displayName(ItemStack item) {
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            return item.getItemMeta().getDisplayName();
        }
        return readableName(item.getType().name());
    }

    private String readableName(String value) {
        if (value == null || value.isBlank()) return "Unknown Item";

        String[] words = value.toLowerCase(Locale.ROOT).replace('_', ' ').trim().split("\\s+");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return result.toString();
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("debug.quests", false)) {
            plugin.getLogger().info("[Quests] " + message);
        }
    }

    private void debugChoice(String message) {
        if (plugin.getConfig().getBoolean("debug.choiceRewards", false)) {
            plugin.getLogger().info("[ChoiceRewards] " + message);
        }
    }

    private void debugReward(String message) {
        if (plugin.getConfig().getBoolean("debug.questRewards", false)) {
            plugin.getLogger().info("[QuestRewards] " + message);
        }
    }

    public record ClaimResult(boolean success, String questName, List<String> rewards, String error) {
        public static ClaimResult failed(String error) {
            return new ClaimResult(false, null, List.of(), error);
        }
    }
}
