package de.deinname.statsplugin.crafting;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class TemplateRecipeManager {

    private final JavaPlugin plugin;
    private final File file;
    private YamlConfiguration config;

    // key = templateId (Result), value = Rezept
    private final Map<String, TemplateRecipe> recipes = new HashMap<>();

    public TemplateRecipeManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "recipes.yml");
        if (!file.exists() && plugin.getResource("recipes.yml") != null) {
            plugin.saveResource("recipes.yml", false);
        }
        this.config = YamlConfiguration.loadConfiguration(file);
        load();
        registerAll();
    }

    public TemplateRecipe get(String templateId) {
        return recipes.get(templateId.toLowerCase());
    }

    public Collection<TemplateRecipe> getAll() {
        return recipes.values();
    }

    public void reload() {
        for (TemplateRecipe recipe : recipes.values()) {
            Bukkit.removeRecipe(new NamespacedKey(plugin, "tpl_" + recipe.getTemplateId().toLowerCase()));
        }
        this.config = YamlConfiguration.loadConfiguration(file);
        load();
        registerAll();
    }

    /**
     * grid[row][col] mit row/col = 0..2
     * Inhalt:
     *  - null
     *  - "tpl:<id>*N"
     *  - "mat:<MATERIAL>*N"
     */
    public void addOrUpdate(String templateId, String[][] grid) {
        TemplateRecipe recipe = new TemplateRecipe(templateId, grid);
        recipes.put(templateId.toLowerCase(), recipe);
        save();
        registerRecipe(recipe);
    }

    private void load() {
        recipes.clear();
        if (!config.isConfigurationSection("recipes")) return;

        for (String id : config.getConfigurationSection("recipes").getKeys(false)) {
            List<String> rows = config.getStringList("recipes." + id + ".rows");
            if (rows == null || rows.size() != 3) continue;

            String[][] grid = new String[3][3];
            boolean any = false;

            for (int r = 0; r < 3; r++) {
                String row = rows.get(r);
                String[] parts = row.split(";", -1);
                if (parts.length != 3) continue;
                for (int c = 0; c < 3; c++) {
                    String token = parts[c];
                    if (token == null || token.equalsIgnoreCase("null") || token.isEmpty()) {
                        grid[r][c] = null;
                    } else {
                        grid[r][c] = token;
                        any = true;
                    }
                }
            }
            if (!any) continue;

            recipes.put(id.toLowerCase(), new TemplateRecipe(id, grid));
        }
    }

    public void save() {
        config.options().setHeader(List.of(
                "Custom template recipes managed by the plugin.",
                "Edit while the server is stopped or use the recipe editor."
        ));
        config.set("recipes", null);

        for (TemplateRecipe r : recipes.values()) {
            String[][] grid = r.getGrid();
            List<String> rows = new ArrayList<>(3);
            for (int row = 0; row < 3; row++) {
                StringBuilder sb = new StringBuilder();
                for (int col = 0; col < 3; col++) {
                    if (col > 0) sb.append(';');
                    String token = grid[row][col];
                    sb.append(token == null ? "null" : token);
                }
                rows.add(sb.toString());
            }
            config.set("recipes." + r.getTemplateId() + ".rows", rows);
        }

        try {
            config.save(file);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void registerAll() {
        for (TemplateRecipe r : recipes.values()) {
            registerRecipe(r);
        }
    }

    @SuppressWarnings("deprecation")
    private void registerRecipe(TemplateRecipe recipe) {
        String templateId = recipe.getTemplateId();
        ItemStack result = plugin.getConfig().getItemStack("saved-items." + templateId);
        if (result == null) {
            plugin.getLogger().warning("[TemplateRecipe] Kein saved-item '" + templateId
                    + "' – Rezept nicht registriert.");
            return;
        }
        result = result.clone();
        var resultMeta = result.getItemMeta();
        if (resultMeta != null) {
            resultMeta.getPersistentDataContainer().set(
                    new de.deinname.statsplugin.core.PluginKeys(plugin).ITEM_TEMPLATE_ID,
                    org.bukkit.persistence.PersistentDataType.STRING,
                    templateId);
            result.setItemMeta(resultMeta);
        }

        NamespacedKey key = new NamespacedKey(plugin, "tpl_" + templateId.toLowerCase());
        Bukkit.removeRecipe(key);

        String[][] grid = recipe.getGrid();

        Map<String, Character> symbolMap = new HashMap<>();
        char next = 'A';

        String[] shape = new String[3];
        for (int row = 0; row < 3; row++) {
            StringBuilder sb = new StringBuilder();
            for (int col = 0; col < 3; col++) {
                String desc = grid[row][col];
                if (desc == null) {
                    sb.append(' ');
                } else {
                    String base = stripAmount(desc); // "tpl:ayri_axe" statt "tpl:ayri_axe*8"
                    Character ch = symbolMap.get(base);
                    if (ch == null) {
                        ch = next++;
                        symbolMap.put(base, ch);
                    }
                    sb.append(ch);
                }
            }
            shape[row] = sb.toString();
        }

        ShapedRecipe r = new ShapedRecipe(key, result.clone());
        r.shape(shape[0], shape[1], shape[2]);

        for (Map.Entry<String, Character> entry : symbolMap.entrySet()) {
            String base = entry.getKey();
            char symbol = entry.getValue();
            RecipeChoice choice = makeChoiceFromDesc(base);
            if (choice == null) {
                plugin.getLogger().warning("[TemplateRecipe] Ungültige Zutat '" + base
                        + "' im Rezept für '" + templateId + "'.");
                continue;
            }
            r.setIngredient(symbol, choice);
        }

        Bukkit.addRecipe(r);
    }

    private String stripAmount(String desc) {
        int star = desc.indexOf('*');
        if (star <= 0) return desc;
        return desc.substring(0, star);
    }

    private RecipeChoice makeChoiceFromDesc(String desc) {
        if (desc == null) return null;

        if (desc.startsWith("tpl:")) {
            String tplName = desc.substring(4);
            ItemStack stack = plugin.getConfig().getItemStack("saved-items." + tplName);
            if (stack == null) return null;
            // Wichtig: nur Material fürs Vanilla-Rezept, Template-Check machen wir im Event
            return new RecipeChoice.MaterialChoice(stack.getType());
        }

        if (desc.startsWith("mat:")) {
            String matName = desc.substring(4);
            Material mat = Material.matchMaterial(matName);
            if (mat == null) return null;
            return new RecipeChoice.MaterialChoice(mat);
        }

        Material m = Material.matchMaterial(desc);
        if (m != null) return new RecipeChoice.MaterialChoice(m);

        return null;
    }
}
