package de.deinname.statsplugin.currency;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.ChatColor;
import org.bukkit.plugin.java.JavaPlugin;

public final class CurrencyFormatter {
    private final JavaPlugin plugin;

    public CurrencyFormatter(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public String legacy(long totalBronze) {
        long[] values = CurrencyManager.fromBronze(totalBronze);
        String symbol = plugin.getConfig().getString("currency.symbol", "⛂");
        StringBuilder output = new StringBuilder();
        appendLegacy(output, values[0], symbol, "gold", "#FFD700");
        appendLegacy(output, values[1], symbol, "silver", "#FFFFFF");
        appendLegacy(output, values[2], symbol, "bronze", "#CD7F32");
        if (output.isEmpty()) appendLegacy(output, 0, symbol, "bronze", "#CD7F32", true);
        return output.toString();
    }

    public String legacyWithLabel(long totalBronze) {
        return "§7Currency: " + legacy(totalBronze);
    }

    public Component component(long totalBronze) {
        long[] values = CurrencyManager.fromBronze(totalBronze);
        String symbol = plugin.getConfig().getString("currency.symbol", "⛂");
        TextComponent.Builder builder = Component.text();
        boolean added = appendComponent(builder, false, values[0], symbol, "gold", "#FFD700");
        added = appendComponent(builder, added, values[1], symbol, "silver", "#FFFFFF");
        appendComponent(builder, added, values[2], symbol, "bronze", "#CD7F32");
        return builder.build();
    }

    private void appendLegacy(StringBuilder output, long value, String symbol, String denomination, String fallback) {
        appendLegacy(output, value, symbol, denomination, fallback, false);
    }

    private void appendLegacy(StringBuilder output, long value, String symbol, String denomination,
                              String fallback, boolean force) {
        if (!force && value == 0 && !plugin.getConfig().getBoolean(
                "currency.showZero" + Character.toUpperCase(denomination.charAt(0)) + denomination.substring(1), true)) {
            return;
        }
        if (!output.isEmpty()) output.append(' ');
        output.append(legacyColor("currency.colors." + denomination, fallback)).append(value).append(symbol);
    }

    private boolean appendComponent(TextComponent.Builder builder, boolean added, long value, String symbol,
                                    String denomination, String fallback) {
        if (value == 0 && !plugin.getConfig().getBoolean(
                "currency.showZero" + Character.toUpperCase(denomination.charAt(0)) + denomination.substring(1), true)) {
            return added;
        }
        if (added) builder.append(Component.space());
        builder.append(colored(value + symbol, "currency.colors." + denomination, fallback));
        return true;
    }

    private Component colored(String text, String path, String fallback) {
        TextColor color = TextColor.fromHexString(plugin.getConfig().getString(path, fallback));
        if (color == null) color = TextColor.fromHexString(fallback);
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private String legacyColor(String path, String fallback) {
        TextColor color = TextColor.fromHexString(plugin.getConfig().getString(path, fallback));
        if (color == null) color = TextColor.fromHexString(fallback);
        String hex = String.format("%06X", color.value());
        StringBuilder output = new StringBuilder("§x");
        for (char character : hex.toCharArray()) output.append(ChatColor.COLOR_CHAR).append(character);
        return output.toString();
    }
}
