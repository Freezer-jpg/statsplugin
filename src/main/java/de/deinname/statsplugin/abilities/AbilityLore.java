package de.deinname.statsplugin.abilities;

import de.deinname.statsplugin.items.ItemStatKeys;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.YamlConfiguration;
import de.deinname.statsplugin.skills.SkillConfigLoader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class AbilityLore {

    private AbilityLore() {}

    public static void appendAbilityLore(JavaPlugin plugin, ItemStack item, ItemStatKeys keys) {
        if (item == null) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;

        PersistentDataContainer pdc = meta.getPersistentDataContainer();

        String id = pdc.get(keys.ABILITY, PersistentDataType.STRING);
        if (id == null || id.isEmpty()) {
            return;
        }

        AbilityDefinition def = AbilityDefinition.byId(id);
        if (def == null) {
            return;
        }

        // values
        int mana = pdc.getOrDefault(keys.ABILITY_MANA, PersistentDataType.INTEGER, 0);
        double cooldown = pdc.getOrDefault(keys.ABILITY_COOLDOWN, PersistentDataType.DOUBLE, 0.0);

        List<Component> lore = meta.lore();
        if (lore == null) lore = new ArrayList<>();

        // gap
        lore.add(Component.text(""));

        // Click-Hinweis abhängig vom Typ
        YamlConfiguration skills = new SkillConfigLoader(plugin).load();
        String trigger = skills.getString("skills." + id + ".trigger.type",
                skills.getString("skills." + id + ".trigger", defaultTrigger(id)));
        String itemTrigger = pdc.get(keys.ABILITY_TRIGGER, PersistentDataType.STRING);
        if (itemTrigger != null && !itemTrigger.isBlank()) trigger = itemTrigger;
        boolean passive = trigger.equalsIgnoreCase("ALWAYS") || trigger.equalsIgnoreCase("REPLACE_ATTACK")
                || pdc.getOrDefault(keys.ABILITY_PASSIVE, PersistentDataType.BYTE, (byte) 0) != 0;
        boolean needsTarget = pdc.getOrDefault(keys.ABILITY_REQUIRES_TARGET, PersistentDataType.BYTE, (byte) 0) != 0;
        String clickHint = " (" + trigger.replace('_', ' ').toUpperCase(Locale.ROOT) + ")";

// NAME + Click-Hinweis
        lore.add(Component.text()
                .append(Component.text("Ability: ", NamedTextColor.GOLD)
                        .decoration(TextDecoration.ITALIC, false))
                .append(Component.text(def.getDisplayName(), NamedTextColor.YELLOW)
                        .decoration(TextDecoration.ITALIC, false))
                .append(Component.text(clickHint, NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false))
                .build());


        // DESCRIPTION
        lore.add(Component.text(def.getDescription(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Trigger: " + readableTrigger(trigger), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Passive: " + (passive ? "Yes" : "No"), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Needs Target: " + (needsTarget ? "Yes" : "No"), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));

        addDetail(lore, skills, id, "damageMultiplier", "Damage", 100.0, "%");
        addDetail(lore, skills, id, "range", "Range", 1.0, " blocks");
        addDetail(lore, skills, id, "radius", "Radius", 1.0, " blocks");
        addDetail(lore, skills, id, "explosionRadius", "Explosion Radius", 1.0, " blocks");
        addDetail(lore, skills, id, "maxTargets", "Max Targets", 1.0, "");

        // MANA & COOLDOWN
        lore.add(Component.text()
                .append(Component.text("Mana: ", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false))
                .append(Component.text(String.valueOf(mana), NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false))
                .append(Component.text("   Cooldown: ", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false))
                .append(Component.text(
                        String.format(Locale.US, "%.1fs", cooldown),
                        NamedTextColor.GREEN
                ).decoration(TextDecoration.ITALIC, false))
                .build());

        meta.lore(lore);
        item.setItemMeta(meta);
    }

    private static void addDetail(List<Component> lore, YamlConfiguration config, String id,
                                  String path, String label, double multiplier, String suffix) {
        String full = "skills." + id + "." + path;
        if (!config.contains(full)) return;
        double value = config.getDouble(full) * multiplier;
        String formatted = Math.abs(value - Math.rint(value)) < 0.0001
                ? String.valueOf((long) Math.rint(value)) : String.format(Locale.US, "%.1f", value);
        lore.add(Component.text(label + ": " + formatted + suffix, NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
    }

    private static String defaultTrigger(String id) {
        return switch (id.toLowerCase(Locale.ROOT)) {
            case "explosive_arrow" -> "BOW_SHOT";
            case "explosive_shot", "mage_beam", "piercing_shot" -> "LEFT_CLICK";
            default -> "RIGHT_CLICK";
        };
    }

    private static String readableTrigger(String trigger) {
        return switch (trigger.toUpperCase(Locale.ROOT)) {
            case "ALWAYS" -> "Always Active";
            case "REPLACE_ATTACK" -> "Replace Next Ready Attack";
            default -> trigger.replace('_', ' ').toLowerCase(Locale.ROOT);
        };
    }
}
