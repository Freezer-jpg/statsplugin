package de.deinname.statsplugin.npcshop;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.persistence.PersistentDataType;
import de.deinname.statsplugin.core.PluginKeys;

/**
 * Uses your existing item template storage: config.yml -> saved-items.<templateId>
 * (created via /itemtpl save <id>).
 */
public final class ConfigTemplateItemProvider implements TemplateItemProvider {

    private final JavaPlugin plugin;
    private final org.bukkit.NamespacedKey templateIdKey;

    public ConfigTemplateItemProvider(JavaPlugin plugin) {
        this.plugin = plugin;
        this.templateIdKey = new PluginKeys(plugin).ITEM_TEMPLATE_ID;
    }

    @Override
    public ItemStack create(String templateId, int amount) {
        if (templateId == null || templateId.isBlank()) return null;
        ItemStack base = plugin.getConfig().getItemStack("saved-items." + templateId);
        if (base == null) return new ItemStack(Material.BARRIER);
        ItemStack out = base.clone();
        out.setAmount(Math.max(1, amount));
        var meta = out.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(templateIdKey, PersistentDataType.STRING, templateId);
            out.setItemMeta(meta);
        }
        return out;
    }

    @Override
    public boolean matches(ItemStack stack, String templateId) {
        if (stack == null || stack.getType() == Material.AIR) return false;
        if (templateId == null || templateId.isBlank()) return false;
        ItemStack base = plugin.getConfig().getItemStack("saved-items." + templateId);
        if (base == null) return false;
        return stack.isSimilar(base);
    }
}
