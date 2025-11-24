package de.deinname.statsplugin.menu;

import java.util.Map;

public final class EquipmentLayout {

    // GUI slots:
    // Armor: 10/19/28/37
    // Rings: 13/14
    // Amulet: 22
    // Glider: 24
    // Gloves: 31
    // Belt: 32
    // Backpack: 33
    // Talismans: 40-43

    public static final Map<Integer, SlotType> SLOTS = Map.ofEntries(
            Map.entry(10, SlotType.HELMET),
            Map.entry(19, SlotType.CHESTPLATE),
            Map.entry(28, SlotType.LEGGINGS),
            Map.entry(37, SlotType.BOOTS),

            Map.entry(13, SlotType.RING),
            Map.entry(14, SlotType.RING),
            Map.entry(22, SlotType.AMULET),
            Map.entry(24, SlotType.GLIDER),

            Map.entry(31, SlotType.GLOVES),
            Map.entry(32, SlotType.BELT),
            Map.entry(33, SlotType.BACKPACK),

            Map.entry(40, SlotType.TALISMAN),
            Map.entry(41, SlotType.TALISMAN),
            Map.entry(42, SlotType.TALISMAN),
            Map.entry(43, SlotType.TALISMAN)
    );

    public enum SlotType {
        HELMET, CHESTPLATE, LEGGINGS, BOOTS,
        GLOVES, RING, AMULET, BELT, BACKPACK, GLIDER, TALISMAN
    }

    private EquipmentLayout() {}
}
