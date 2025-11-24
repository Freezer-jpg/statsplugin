package de.deinname.statsplugin.quests.item;

import de.deinname.statsplugin.core.PluginKeys;
import de.deinname.statsplugin.quests.QuestItemService;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class QuestItemIdentity {
    private final NamespacedKey templateIdKey;
    private final QuestItemService questItems;

    public QuestItemIdentity(JavaPlugin plugin) {
        this.templateIdKey = new PluginKeys(plugin).ITEM_TEMPLATE_ID;
        this.questItems = new QuestItemService(plugin);
    }

    public String templateId(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer()
                .get(templateIdKey, PersistentDataType.STRING);
    }

    public boolean matches(ItemStack item, String templateId, String questItemId) {
        if (item == null || item.getType().isAir()) return false;
        if (templateId != null && templateId.equalsIgnoreCase(templateId(item))) return true;
        return questItemId != null && questItems.isQuestItem(item, questItemId);
    }
}
