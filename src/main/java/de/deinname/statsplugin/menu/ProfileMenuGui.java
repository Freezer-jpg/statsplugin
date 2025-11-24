package de.deinname.statsplugin.menu;

import de.deinname.statsplugin.PlayerLevel;
import de.deinname.statsplugin.PlayerStats;
import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.foraging.PlayerForaging;
import de.deinname.statsplugin.mining.PlayerMining;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;
import java.util.Locale;

public final class ProfileMenuGui {
    private final StatsManager stats;
    private final boolean miningAvailable;
    private final boolean foragingAvailable;

    public ProfileMenuGui(StatsManager stats, boolean miningAvailable, boolean foragingAvailable) {
        this.stats = stats;
        this.miningAvailable = miningAvailable;
        this.foragingAvailable = foragingAvailable;
    }

    public void openProfile(Player player) {
        Inventory inv = inventory(ProfileMenuHolder.View.PROFILE, "§8Your Profile", 27);
        PlayerLevel level = stats.getLevel(player);
        PlayerStats s = stats.getStats(player);
        inv.setItem(10, item(Material.PLAYER_HEAD, "§aOverview", List.of(
                "§7Player: §f" + player.getName(), "§7Base Level: §e" + level.getLevel(),
                "§7Base XP: §f" + whole(level.getXP()) + "/" + whole(level.getRequiredXP()),
                "§7Unspent Attribute Points: §e" + level.getSkillPoints())));
        inv.setItem(12, item(Material.IRON_SWORD, "§cCombat Stats", List.of(
                stat("Damage", s.getDamage()), stat("Armor", s.getArmor()), stat("Crit Chance", s.getCritChance()) + "%",
                stat("Crit Damage", s.getCritDamage()) + "%", stat("Attack Speed", s.getAttackSpeed()), stat("Range", s.getRange()),
                stat("Health", s.getHealth()), stat("Mana", s.getMana()), stat("Mana Regen", s.getManaRegen()),
                stat("Health Regen", s.getHealthRegen()), stat("Block Chance", s.getBlockChance()) + "%")));
        inv.setItem(14, item(Material.NETHER_STAR, "§eAttributes", List.of(
                stat("Strength", s.getStrength()), stat("Dexterity", s.getDexterity()),
                stat("Intelligence", s.getIntelligence()), stat("Wisdom", s.getWisdom()),
                "", "§7Unspent Points: §e" + level.getSkillPoints(), "§eClick to spend points")));
        inv.setItem(16, item(Material.EXPERIENCE_BOTTLE, "§bSkills", List.of(
                "§7Mining Level: §e" + stats.getMining(player).getLevel(),
                "§7Foraging Level: §e" + stats.getForaging(player).getLevel(), "", "§eClick to open")));
        PlayerMining mining = stats.getMining(player);
        PlayerForaging foraging = stats.getForaging(player);
        inv.setItem(18, item(Material.DIAMOND_AXE, "§6Gathering Stats", List.of(
                stat("Breaking Power", mining.getFinalBreakingPower()),
                stat("Mining Speed", mining.getFinalMiningSpeed() * 100) + "%",
                stat("Mining Luck", mining.getFinalMiningLuck()),
                stat("Foraging Power", foraging.getFinalForagingPower()),
                stat("Foraging Speed", foraging.getFinalForagingSpeed() * 100) + "%",
                stat("Foraging Fortune", foraging.getFinalForagingFortune()))));
        inv.setItem(22, back());
        player.openInventory(inv);
    }

    public void openSkills(Player player) {
        Inventory inv = inventory(ProfileMenuHolder.View.SKILLS, "§8Skills", 27);
        PlayerMining mining = stats.getMining(player);
        PlayerForaging foraging = stats.getForaging(player);
        inv.setItem(11, skill(Material.IRON_PICKAXE, "§bMining", miningAvailable,
                mining.getLevel(), mining.getXP(), mining.getRequiredXP(),
                "Breaking Power", mining.getFinalBreakingPower(), "Mining Speed", mining.getFinalMiningSpeed() * 100,
                "Mining Luck", mining.getFinalMiningLuck()));
        inv.setItem(15, skill(Material.IRON_AXE, "§aForaging", foragingAvailable,
                foraging.getLevel(), foraging.getXP(), foraging.getRequiredXP(),
                "Foraging Power", foraging.getFinalForagingPower(), "Foraging Speed", foraging.getFinalForagingSpeed() * 100,
                "Foraging Fortune", foraging.getFinalForagingFortune()));
        inv.setItem(22, back());
        player.openInventory(inv);
    }

    public void openMining(Player player) {
        PlayerMining m = stats.getMining(player);
        openDetails(player, ProfileMenuHolder.View.MINING, "Mining Details", Material.DIAMOND_PICKAXE,
                List.of("§7Level: §e" + m.getLevel(), "§7XP: §f" + whole(m.getXP()) + "/" + whole(m.getRequiredXP()), "",
                        stat("Breaking Power", m.getFinalBreakingPower()), "§8Allows mining stronger resources.",
                        stat("Mining Speed", m.getFinalMiningSpeed() * 100) + "%", "§8Reduces mining time.",
                        stat("Mining Luck", m.getFinalMiningLuck()), "§8Increases resource drops."));
    }

    public void openForaging(Player player) {
        PlayerForaging f = stats.getForaging(player);
        openDetails(player, ProfileMenuHolder.View.FORAGING, "Foraging Details", Material.DIAMOND_AXE,
                List.of("§7Level: §e" + f.getLevel(), "§7XP: §f" + whole(f.getXP()) + "/" + whole(f.getRequiredXP()), "",
                        stat("Foraging Power", f.getFinalForagingPower()), "§8Allows chopping stronger trees.",
                        stat("Foraging Speed", f.getFinalForagingSpeed() * 100) + "%", "§8Reduces chopping time.",
                        stat("Foraging Fortune", f.getFinalForagingFortune()), "§8Increases woodcutting drops."));
    }

    private void openDetails(Player player, ProfileMenuHolder.View view, String title, Material material, List<String> lore) {
        Inventory inv = inventory(view, "§8" + title, 27);
        inv.setItem(13, item(material, "§e" + title, lore));
        inv.setItem(22, back());
        player.openInventory(inv);
    }

    private Inventory inventory(ProfileMenuHolder.View view, String title, int size) {
        Inventory inv = Bukkit.createInventory(new ProfileMenuHolder(view), size, title);
        StatsMenuGui.fill(inv);
        return inv;
    }

    private ItemStack skill(Material material, String name, boolean available, int level, double xp, double needed,
                            String a, double av, String b, double bv, String c, double cv) {
        if (!available) return item(material, name, List.of("§7Currently unavailable"));
        return item(material, name, List.of("§7Level: §e" + level, "§7XP: §f" + whole(xp) + "/" + whole(needed), "",
                stat(a, av), stat(b, bv) + "%", stat(c, cv), "", "§eClick for details"));
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE,
                ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack back() { return item(Material.ARROW, "§eBack", List.of("§7Return to the previous menu")); }
    public boolean isMiningAvailable() { return miningAvailable; }
    public boolean isForagingAvailable() { return foragingAvailable; }
    private static String stat(String name, double value) { return "§7" + name + ": §f" + fmt(value); }
    private static String whole(double value) { return String.valueOf((long) Math.floor(value)); }
    private static String fmt(double value) {
        return Math.abs(value - Math.rint(value)) < 0.0001 ? String.valueOf((long) Math.rint(value))
                : String.format(Locale.US, "%.2f", value);
    }
}
