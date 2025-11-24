package de.deinname.statsplugin.npcshop;

import org.bukkit.inventory.ItemStack;

/**
 * Adapter so NPC shops can offer either vanilla materials or your saved templates
 * (config.yml -> saved-items.<templateId>).
 */
public interface TemplateItemProvider {

    /** Create a new ItemStack from a template id. Return null if not found. */
    ItemStack create(String templateId, int amount);

    /** Returns true if the stack should count as this template id for selling. */
    boolean matches(ItemStack stack, String templateId);
}
