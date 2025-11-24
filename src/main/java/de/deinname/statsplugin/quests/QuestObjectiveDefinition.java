package de.deinname.statsplugin.quests;

import de.deinname.statsplugin.quests.area.QuestAreaAction;

import java.util.List;

public record QuestObjectiveDefinition(
        String id,
        Type type,
        String mobId,
        String entityType,
        String questItemId,
        String npcId,
        String areaId,
        String objectId,
        String templateId,
        String lootbagId,
        String recipeId,
        String shopId,
        String item,
        String teleporterId,
        String resourceId,
        List<String> blocks,
        boolean consume,
        List<QuestAreaAction> onUse,
        List<QuestAreaAction> onComplete,
        String display,
        int amount
) {
    public enum Type {
        KILL_MOB,
        KILL_ENTITY,
        COLLECT_ITEM,
        TALK_TO_NPC,
        ENTER_AREA,
        EXIT_AREA,
        INTERACT_OBJECT,
        GATHER_OBJECT,
        EQUIP_ITEM,
        USE_ITEM,
        HAVE_ITEM,
        DELIVER_ITEM,
        OPEN_LOOTBAG,
        CRAFT_RECIPE,
        OPEN_SHOP,
        BUY_FROM_SHOP,
        SELL_TO_SHOP,
        UNLOCK_TELEPORTER,
        USE_TELEPORTER,
        MINE_RESOURCE,
        FORAGE_RESOURCE,
        FORAGE_BLOCK,
        CHOP_TREE,
        CHOP_LOG,
        REACH_LOCATION,
        MINE_BLOCK
    }

    public QuestObjectiveDefinition {
        blocks = blocks == null ? List.of() : List.copyOf(blocks);
        onUse = onUse == null ? List.of() : List.copyOf(onUse);
        onComplete = onComplete == null ? List.of() : List.copyOf(onComplete);
    }

    public boolean matchesMob(String value) {
        return value != null && mobId != null && mobId.equalsIgnoreCase(value);
    }

    public boolean matchesQuestItem(String value) {
        return value != null && questItemId != null && questItemId.equalsIgnoreCase(value);
    }

    public boolean matchesTemplate(String value) {
        return value != null && templateId != null && templateId.equalsIgnoreCase(value);
    }

    public boolean matchesEntityType(String value) {
        return value != null && entityType != null && entityType.equalsIgnoreCase(value);
    }

    public boolean matchesArea(String value) {
        return value != null && areaId != null && areaId.equalsIgnoreCase(value);
    }

    public boolean matchesObject(String value) {
        return value != null && objectId != null && objectId.equalsIgnoreCase(value);
    }

    public int requiredAmount() {
        return Math.max(1, amount);
    }

    public String displayName() {
        if (display != null && !display.isBlank()) return display;
        return switch (type) {
            case KILL_MOB -> "Kill " + readable(mobId);
            case KILL_ENTITY -> "Kill " + readable(entityType);
            case COLLECT_ITEM -> "Collect " + readable(questItemId);
            case TALK_TO_NPC -> "Talk to " + readable(npcId);
            case ENTER_AREA -> "Enter " + readable(areaId);
            case EXIT_AREA -> "Leave " + readable(areaId);
            case INTERACT_OBJECT -> "Interact with " + readable(objectId);
            case GATHER_OBJECT -> "Gather " + readable(objectId);
            case EQUIP_ITEM -> "Equip " + readable(itemId());
            case USE_ITEM -> "Use " + readable(itemId());
            case HAVE_ITEM -> "Have " + readable(itemId());
            case DELIVER_ITEM -> "Deliver " + readable(itemId());
            case OPEN_LOOTBAG -> "Open " + readable(lootbagId);
            case CRAFT_RECIPE -> "Craft " + readable(recipeId);
            case OPEN_SHOP -> "Open " + readable(shopId);
            case BUY_FROM_SHOP -> "Buy from " + readable(shopId);
            case SELL_TO_SHOP -> "Sell to " + readable(shopId);
            case UNLOCK_TELEPORTER -> "Unlock " + readable(teleporterId);
            case USE_TELEPORTER -> "Use " + readable(teleporterId);
            case MINE_RESOURCE -> "Mine " + readable(resourceId);
            case FORAGE_RESOURCE -> "Forage " + readable(resourceId);
            case FORAGE_BLOCK -> "Forage " + readable(resourceId);
            case CHOP_TREE -> "Chop " + readable(resourceId);
            case CHOP_LOG -> "Chop " + readable(resourceId);
            case REACH_LOCATION -> "Reach Location";
            case MINE_BLOCK -> "Mine Blocks";
        };
    }

    private String itemId() {
        return templateId != null ? templateId : questItemId;
    }

    private String readable(String value) {
        if (value == null || value.isBlank()) return "Objective";
        String[] parts = value.toLowerCase().split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.isEmpty() ? value : out.toString();
    }
}
