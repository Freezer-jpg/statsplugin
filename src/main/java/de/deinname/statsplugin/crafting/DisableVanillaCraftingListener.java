package de.deinname.statsplugin.crafting;

import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.Keyed;

/**
 * Blockt alle normalen Craftingrezepte.
 * Erlaubt werden nur die Template-Rezepte deines Plugins (Key: "tpl_...").
 */
public class DisableVanillaCraftingListener implements Listener {

    private final JavaPlugin plugin;

    public DisableVanillaCraftingListener(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        CraftingInventory inv = e.getInventory();
        Recipe recipe = e.getRecipe();
        if (recipe == null) return;

        // --- Erlauben: unsere eigenen Template-Rezepte ---
        // Die haben einen NamespacedKey(plugin, "tpl_<id>")
        NamespacedKey key = null;

        if (recipe instanceof ShapedRecipe sr) {
            key = sr.getKey();
        } else if (recipe instanceof Keyed keyed) {
            key = keyed.getKey();
        }

        if (key != null) {
            // Nur unsere Plugin-Namespace und Key beginnt mit "tpl_"
            boolean isOurTemplateRecipe =
                    key.getNamespace().equalsIgnoreCase(plugin.getName())
                            && key.getKey().startsWith("tpl_");

            if (isOurTemplateRecipe) {
                // Template-Rezept -> NICHT blocken
                return;
            }
        }

        // Alles andere: Ergebnis weg → Crafting quasi deaktiviert
        inv.setResult(null);
    }
}
