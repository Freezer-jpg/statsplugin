package de.deinname.statsplugin.quests;

import java.util.List;

public record QuestRewardDefinition(
        int xp,
        long bronze,
        long silver,
        long gold,
        List<ItemReward> items,
        ChoiceItems choiceItems,
        List<TeleporterReward> teleporters
) {
    public static QuestRewardDefinition empty() {
        return new QuestRewardDefinition(0, 0, 0, 0, List.of(), ChoiceItems.empty(), List.of());
    }

    public QuestRewardDefinition {
        teleporters = teleporters == null ? List.of() : List.copyOf(teleporters);
    }

    public long totalBronze() {
        return gold * 10_000L + silver * 100L + bronze;
    }

    public record ItemReward(String templateId, int amount) {
        public int safeAmount() {
            return Math.max(1, amount);
        }
    }

    public record TeleporterReward(String teleporterId, String display) {}

    public record ChoiceItems(int choose, List<ItemReward> items) {
        public ChoiceItems {
            items = items == null ? List.of() : List.copyOf(items);
        }

        public static ChoiceItems empty() {
            return new ChoiceItems(0, List.of());
        }

        public boolean required() {
            return choose > 0 && !items.isEmpty();
        }
    }
}
