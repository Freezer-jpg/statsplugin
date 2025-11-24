package de.deinname.statsplugin.quests;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class BoarTuskQuestItem {

    private static final String BOAR_TUSK_ID = "boar_tusk";

    private BoarTuskQuestItem() {
    }

    public static ItemStack create(JavaPlugin plugin) {
        return new QuestItemService(plugin).createQuestItem(BOAR_TUSK_ID);
    }

    public static boolean isBoarTusk(JavaPlugin plugin, ItemStack item) {
        return new QuestItemService(plugin).isQuestItem(item, BOAR_TUSK_ID);
    }

    public static int count(Player player, JavaPlugin plugin) {
        return new QuestItemService(plugin).countQuestItems(player, BOAR_TUSK_ID);
    }

    public static boolean has(Player player, JavaPlugin plugin, int amount) {
        return count(player, plugin) >= amount;
    }

    public static boolean remove(Player player, JavaPlugin plugin, int amount) {
        return new QuestItemService(plugin).removeQuestItems(player, BOAR_TUSK_ID, amount);
    }
}
