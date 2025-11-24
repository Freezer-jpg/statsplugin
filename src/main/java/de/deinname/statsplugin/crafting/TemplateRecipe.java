package de.deinname.statsplugin.crafting;

/**
 * Repräsentiert ein 3x3-Rezept für ein Template-Item.
 *
 * grid[row][col] mit row/col = 0..2
 * Zellen-Inhalt:
 *  - null        -> leer
 *  - "tpl:<id>"  -> Template-Zutat (saved-items.<id> in config)
 *  - "mat:<MAT>" -> Vanilla-Material-Zutat (optional)
 */
public class TemplateRecipe {

    private final String templateId;
    private final String[][] grid; // 3 x 3

    public TemplateRecipe(String templateId, String[][] grid) {
        this.templateId = templateId;
        this.grid = grid;
    }

    public String getTemplateId() {
        return templateId;
    }

    public String[][] getGrid() {
        return grid;
    }
}
