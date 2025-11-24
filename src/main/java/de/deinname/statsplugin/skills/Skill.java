package de.deinname.statsplugin.skills;

import org.bukkit.Material;
import java.util.Set;

public interface Skill {
    String id();
    String displayName();
    String description();
    Material icon();
    boolean enabled();
    double manaCost();
    double cooldownSeconds();
    int requiredLevel();
    SkillTriggerConfig triggerConfig();
    default Set<String> requiredWeaponTypes() { return triggerConfig().requiredWeaponTypes(); }
    default SkillTrigger trigger() { return triggerConfig().type(); }
    SkillType type();
    SkillCastResult cast(SkillCastContext context);
}
