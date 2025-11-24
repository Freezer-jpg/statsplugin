package de.deinname.statsplugin.quests;

import de.deinname.statsplugin.core.PluginKeys;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class QuestItemService {
    private final JavaPlugin plugin;
    private final NamespacedKey questItemIdKey;

    public QuestItemService(JavaPlugin plugin) {
        this.plugin = plugin;
        this.questItemIdKey = new PluginKeys(plugin).QUEST_ITEM_ID;
    }

    public ItemStack createQuestItem(String questItemId) {
        if (questItemId == null || questItemId.isBlank()) return new ItemStack(Material.BARRIER);

        ItemStack item = plugin.getConfig().getItemStack("saved-items." + questItemId);
        if (item == null || item.getType().isAir()) {
            item = plugin.getConfig().getItemStack("saved-items." + questItemId + "_quest_item");
        }
        if ((item == null || item.getType().isAir()) && "boar_tusk".equalsIgnoreCase(questItemId)) {
            item = plugin.getConfig().getItemStack("saved-items.boar_quest_item");
        }
        if (item == null || item.getType().isAir()) {
            item = fallbackItem(questItemId);
        } else {
            item = item.clone();
        }

        item.setAmount(1);
        markQuestItem(item, questItemId);
        return item;
    }

    public boolean isQuestItem(ItemStack stack, String questItemId) {
        if (stack == null || stack.getType().isAir()) return false;
        if (questItemId == null || questItemId.isBlank()) return false;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return false;
        String id = meta.getPersistentDataContainer().get(questItemIdKey, PersistentDataType.STRING);
        return questItemId.equalsIgnoreCase(id);
    }

    public int countQuestItems(Player player, String questItemId) {
        int count = 0;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (isQuestItem(stack, questItemId)) count += stack.getAmount();
        }
        return count;
    }

    public boolean removeQuestItems(Player player, String questItemId, int amount) {
        if (amount <= 0) return true;
        if (countQuestItems(player, questItemId) < amount) return false;

        int remaining = amount;
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!isQuestItem(stack, questItemId)) continue;

            int take = Math.min(stack.getAmount(), remaining);
            stack.setAmount(stack.getAmount() - take);
            remaining -= take;
            player.getInventory().setItem(slot, stack.getAmount() <= 0 ? null : stack);

            if (remaining <= 0) return true;
        }
        return false;
    }

    public String getQuestItemId(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return null;
        return meta.getPersistentDataContainer().get(questItemIdKey, PersistentDataType.STRING);
    }

    private ItemStack fallbackItem(String questItemId) {
        ItemStack item = new ItemStack(Material.BONE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(toDisplayName(questItemId));
            item.setItemMeta(meta);
        }
        return item;
    }

    private void markQuestItem(ItemStack item, String questItemId) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        meta.getPersistentDataContainer().set(questItemIdKey, PersistentDataType.STRING, questItemId);
        item.setItemMeta(meta);
    }

    private String toDisplayName(String questItemId) {
        if ("boar_tusk".equalsIgnoreCase(questItemId)) return "Boar Tusk";
        String[] parts = questItemId.toLowerCase().split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.isEmpty() ? "Quest Item" : out.toString();
    }
}
