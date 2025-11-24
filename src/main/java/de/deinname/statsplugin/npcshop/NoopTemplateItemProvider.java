package de.deinname.statsplugin.npcshop;

import org.bukkit.inventory.ItemStack;

public final class NoopTemplateItemProvider implements TemplateItemProvider {
    @Override public ItemStack create(String templateId, int amount) { return null; }
    @Override public boolean matches(ItemStack stack, String templateId) { return false; }
}
