package de.deinname.statsplugin.backpack;

public final class BackpackLevel {
    private BackpackLevel() {}

    public static int pagesForModel(int model) {
        return switch (model) {
            case 4005 -> 2;  // level 1
            case 4015 -> 4;  // level 2
            case 4025 -> 6;  // level 3
            default -> 0;
        };
    }
}
