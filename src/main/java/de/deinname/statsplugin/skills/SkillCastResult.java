package de.deinname.statsplugin.skills;

public record SkillCastResult(boolean success, String failureMessage) {
    public static SkillCastResult ok() { return new SkillCastResult(true, null); }
    public static SkillCastResult fail(String message) { return new SkillCastResult(false, message); }
}
