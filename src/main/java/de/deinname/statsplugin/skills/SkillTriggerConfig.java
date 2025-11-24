package de.deinname.statsplugin.skills;

import java.util.Set;

public record SkillTriggerConfig(SkillTrigger type, boolean allowAir, boolean allowBlock,
                                 boolean allowEntity, boolean requireWeapon,
                                 Set<String> requiredWeaponTypes) {
    public boolean allows(SkillInteraction interaction) {
        return switch (interaction) {
            case AIR -> allowAir;
            case BLOCK -> allowBlock;
            case ENTITY -> allowEntity;
            default -> true;
        };
    }
}
