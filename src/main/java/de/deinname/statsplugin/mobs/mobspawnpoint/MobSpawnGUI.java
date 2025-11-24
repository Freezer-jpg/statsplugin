package de.deinname.statsplugin.mobs.mobspawnpoint;

import de.deinname.statsplugin.mobs.CustomMobType;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class MobSpawnGUI implements Listener {

    private enum SortMode { DISTANCE, MOBID, WORLD, ID }

    private final JavaPlugin plugin;
    private final MobSpawnStore store;
    private final MobSpawnManager manager;
    private final SignInputService input;

    private final Map<UUID, SortMode> sortMode = new HashMap<>();
    private final Map<UUID, Integer> listPage = new HashMap<>();

    private final Map<UUID, Draft> drafts = new HashMap<>();

    private static class Draft {
        boolean edit;
        String editId;

        String mobId = "wild_boar";
        int level = 1;
        double home = 10;
        double leash = 25;
        int maxAlive = 2;
        int delay = 20;

        String aiProfile = "vanilla";      // vanilla | wild_boar

        String assistMode = "vanilla";     // vanilla | custom | off
        double assistRange = 12.0;         // only used if custom
    }

    public MobSpawnGUI(JavaPlugin plugin, MobSpawnStore store, MobSpawnManager manager, SignInputService input) {
        this.plugin = plugin;
        this.store = store;
        this.manager = manager;
        this.input = input;
    }

    public void openMain(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, "§0Mob Spawns");

        inv.setItem(11, button(Material.BOOK, "§fList", List.of("§7Alle Spawnpoints anzeigen")));
        inv.setItem(13, button(Material.ANVIL, "§aCreate", List.of("§7Neuen Spawnpoint erstellen")));
        inv.setItem(15, button(Material.COMPASS, "§eSort", List.of("§7Sortierung ändern", "§7Aktuell: §f" + getSort(p))));

        fillGlass(inv);
        p.openInventory(inv);
    }

    public void openList(Player p, int page) {
        listPage.put(p.getUniqueId(), page);

        Inventory inv = Bukkit.createInventory(null, 54, "§0Mob Spawns §8| §7List");

        List<MobSpawnPoint> points = getSortedPoints(p);

        int perPage = 45;
        int start = page * perPage;
        int end = Math.min(points.size(), start + perPage);

        for (int i = start; i < end; i++) {
            MobSpawnPoint sp = points.get(i);
            inv.setItem(i - start, spawnItem(sp));
        }

        inv.setItem(45, button(Material.ARROW, "§7Prev", List.of("§7Vorherige Seite")));
        inv.setItem(49, button(Material.BARRIER, "§cBack", List.of("§7Back")));
        inv.setItem(53, button(Material.ARROW, "§7Next", List.of("§7Nächste Seite")));

        inv.setItem(47, button(Material.ANVIL, "§aCreate", List.of("§7Neuen Spawnpoint erstellen")));
        inv.setItem(51, button(Material.COMPASS, "§eSort", List.of("§7Aktuell: §f" + getSort(p))));

        fillGlassRow(inv, 45, 54);
        p.openInventory(inv);
    }

    public void openCreate(Player p) {
        Draft d = drafts.computeIfAbsent(p.getUniqueId(), k -> new Draft());
        d.edit = false;
        d.editId = null;

        Inventory inv = Bukkit.createInventory(null, 45, "§0Mob Spawns §8| §aCreate");
        buildEditCreate(inv, d, false);
        p.openInventory(inv);
    }

    public void openEdit(Player p, MobSpawnPoint sp) {
        Draft d = drafts.computeIfAbsent(p.getUniqueId(), k -> new Draft());
        d.edit = true;
        d.editId = sp.id();
        d.mobId = sp.mobId();
        d.level = sp.level();
        d.home = sp.homeRadius();
        d.leash = sp.leashRadius();
        d.maxAlive = sp.maxAlive();
        d.delay = sp.respawnDelaySeconds();

        d.aiProfile = sp.aiProfile();
        d.assistMode = sp.assistMode();
        d.assistRange = sp.assistRange();

        Inventory inv = Bukkit.createInventory(null, 45, "§0Mob Spawns §8| §eEdit §7" + sp.id());
        buildEditCreate(inv, d, true);
        p.openInventory(inv);
    }

    public void openMobSelect(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, "§0Select Mob");

        List<CustomMobType> types = Arrays.stream(CustomMobType.values())
                .sorted(Comparator.comparing(CustomMobType::getId))
                .toList();

        int slot = 0;
        for (CustomMobType t : types) {
            if (slot >= 45) break;
            inv.setItem(slot++, button(Material.ZOMBIE_SPAWN_EGG, "§a" + t.getId(), List.of("§7Click to select")));
        }

        inv.setItem(45, button(Material.ARROW, "§7Back", List.of("§7Back")));
        inv.setItem(49, button(Material.OAK_SIGN, "§eSearch", List.of("§7Search via chat")));
        fillGlassRow(inv, 45, 54);

        p.openInventory(inv);
    }

    private void buildEditCreate(Inventory inv, Draft d, boolean isEdit) {
        inv.clear();

        inv.setItem(10, button(Material.ZOMBIE_SPAWN_EGG, "§fMob: §a" + d.mobId, List.of("§7Click to change")));
        inv.setItem(12, button(Material.EXPERIENCE_BOTTLE, "§fLevel: §e" + d.level, List.of("§7Click to edit")));
        inv.setItem(14, button(Material.PINK_STAINED_GLASS_PANE, "§fHomeRadius: §d" + fmt(d.home), List.of("§7Click to edit")));
        inv.setItem(16, button(Material.PURPLE_STAINED_GLASS_PANE, "§fLeashRadius: §5" + fmt(d.leash), List.of("§7Click to edit")));

        inv.setItem(28, button(Material.PLAYER_HEAD, "§fMaxAlive: §e" + d.maxAlive, List.of("§7Click to edit")));
        inv.setItem(30, button(Material.CLOCK, "§fRespawnDelay: §e" + d.delay + "s", List.of("§7Click to edit")));

        inv.setItem(32, button(Material.MAP, "§fCenter: §7your position", List.of(
                "§7When creating, your current position is used.",
                "§7Im Edit: Set center to you (click)"
        )));

        String aiNice = d.aiProfile.equalsIgnoreCase("wild_boar") ? "Custom (Wild Boar)" : "Vanilla";
        inv.setItem(18, button(Material.IRON_SWORD, "§fAI: §e" + aiNice, List.of("§7Click to toggle")));

        String assistNice = switch (d.assistMode.toLowerCase()) {
            case "custom" -> "Custom";
            case "off" -> "Off";
            default -> "Vanilla";
        };
        inv.setItem(20, button(Material.BELL, "§fAssist: §e" + assistNice, List.of("§7Click to cycle")));

        inv.setItem(22, button(Material.SPYGLASS, "§fAssistRange: §e" + fmt(d.assistRange),
                List.of("§7Only used when Assist=Custom", "§7Click to edit")));

        if (!isEdit) {
            inv.setItem(40, button(Material.LIME_CONCRETE, "§aCreate", List.of("§7Create spawn point")));
        } else {
            inv.setItem(40, button(Material.YELLOW_CONCRETE, "§eSave", List.of("§7Save changes")));
        }

        inv.setItem(44, button(Material.BARRIER, "§cBack", List.of("§7Back")));
        fillGlass(inv);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView() == null) return;
        String title = e.getView().getTitle();
        if (!title.startsWith("§0Mob Spawns") && !title.startsWith("§0Select Mob")) return;

        e.setCancelled(true);

        ItemStack it = e.getCurrentItem();
        if (it == null || it.getType() == Material.AIR) return;

        if (title.equals("§0Mob Spawns")) {
            switch (e.getRawSlot()) {
                case 11 -> openList(p, 0);
                case 13 -> openCreate(p);
                case 15 -> { cycleSort(p); openMain(p); }
            }
            return;
        }

        if (title.startsWith("§0Mob Spawns §8| §7List")) {
            int slot = e.getRawSlot();
            if (slot >= 0 && slot < 45) {
                MobSpawnPoint sp = getPointFromItem(it);
                if (sp == null) return;

                if (e.getClick().isLeftClick()) {
                    Location c = sp.centerOrNull();
                    if (c != null) {
                        p.teleport(c);
                        p.sendMessage("§aTP → §e" + sp.id());
                    } else p.sendMessage("§cWorld not loaded: " + sp.worldName());
                } else if (e.getClick().isRightClick()) {
                    store.delete(sp.id());
                    manager.onSpawnPointRemoved(sp.id());
                    p.sendMessage("§cDeleted: §e" + sp.id());
                    openList(p, listPage.getOrDefault(p.getUniqueId(), 0));
                } else if (e.getClick() == ClickType.MIDDLE) {
                    openEdit(p, sp);
                }
                return;
            }

            if (slot == 45) {
                int page = Math.max(0, listPage.getOrDefault(p.getUniqueId(), 0) - 1);
                openList(p, page);
            } else if (slot == 53) {
                int page = listPage.getOrDefault(p.getUniqueId(), 0) + 1;
                openList(p, page);
            } else if (slot == 49) {
                openMain(p);
            } else if (slot == 47) {
                openCreate(p);
            } else if (slot == 51) {
                cycleSort(p);
                openList(p, listPage.getOrDefault(p.getUniqueId(), 0));
            }
            return;
        }

        if (title.startsWith("§0Mob Spawns §8| §aCreate") || title.startsWith("§0Mob Spawns §8| §eEdit")) {
            Draft d = drafts.computeIfAbsent(p.getUniqueId(), k -> new Draft());
            int slot = e.getRawSlot();

            if (slot == 10) { openMobSelect(p); return; }

            if (slot == 18) { // AI toggle
                d.aiProfile = d.aiProfile.equalsIgnoreCase("wild_boar") ? "vanilla" : "wild_boar";
                reopenEdit(p, d);
                return;
            }

            if (slot == 20) { // Assist cycle
                d.assistMode = switch (d.assistMode.toLowerCase()) {
                    case "vanilla" -> "custom";
                    case "custom" -> "off";
                    default -> "vanilla";
                };
                reopenEdit(p, d);
                return;
            }

            if (slot == 22) { // Assist range
                input.ask(p, "AssistRange (z.B. 12)", s -> {
                    Double v = tryParseDouble(s);
                    if (v == null || v < 0.0 || v > 200.0) {
                        p.sendMessage("§cUngültig (0-200).");
                        reopenEdit(p, d);
                        return;
                    }
                    d.assistRange = v;
                    reopenEdit(p, d);
                });
                return;
            }

            if (slot == 12) {
                input.ask(p, "Level eingeben (z.B. 8)", s -> {
                    Integer v = tryParseInt(s);
                    if (v == null || v < 1) { p.sendMessage("§cUngültiger Level."); reopenEdit(p, d); return; }
                    d.level = v;
                    reopenEdit(p, d);
                });
                return;
            }

            if (slot == 14) {
                input.ask(p, "HomeRadius eingeben (z.B. 10)", s -> {
                    Double v = tryParseDouble(s);
                    if (v == null || v < 0.5) { p.sendMessage("§cUngültiger Wert."); reopenEdit(p, d); return; }
                    d.home = v;
                    if (d.leash < d.home) d.leash = d.home;
                    reopenEdit(p, d);
                });
                return;
            }

            if (slot == 16) {
                input.ask(p, "LeashRadius eingeben (z.B. 25)", s -> {
                    Double v = tryParseDouble(s);
                    if (v == null || v < d.home) { p.sendMessage("§cLeash muss >= Home sein."); reopenEdit(p, d); return; }
                    d.leash = v;
                    reopenEdit(p, d);
                });
                return;
            }

            if (slot == 28) {
                input.ask(p, "MaxAlive eingeben (z.B. 2)", s -> {
                    Integer v = tryParseInt(s);
                    if (v == null || v < 1 || v > 100) { p.sendMessage("§cUngültig (1-100)."); reopenEdit(p, d); return; }
                    d.maxAlive = v;
                    reopenEdit(p, d);
                });
                return;
            }

            if (slot == 30) {
                input.ask(p, "RespawnDelaySeconds (z.B. 20)", s -> {
                    Integer v = tryParseInt(s);
                    if (v == null || v < 0 || v > 86400) { p.sendMessage("§cUngültig (0-86400)."); reopenEdit(p, d); return; }
                    d.delay = v;
                    reopenEdit(p, d);
                });
                return;
            }

            if (slot == 32) {
                if (d.edit && d.editId != null) {
                    MobSpawnPoint sp = store.get(d.editId).orElse(null);
                    if (sp != null) {
                        Location loc = p.getLocation();
                        sp.setWorldName(loc.getWorld().getName());
                        sp.setCenter(loc.getX(), loc.getY(), loc.getZ());
                        store.upsert(sp);
                        p.sendMessage("§aCenter updated to your position.");
                        reopenEdit(p, d);
                    }
                } else {
                    p.sendMessage("§7Beim Create wird automatisch deine Position genommen.");
                }
                return;
            }

            if (slot == 40) {
                if (!d.edit) {
                    Location loc = p.getLocation();
                    String id = store.nextId();

                    MobSpawnPoint sp = new MobSpawnPoint(
                            id, d.mobId, d.level,
                            loc.getWorld().getName(),
                            loc.getX(), loc.getY(), loc.getZ(),
                            d.home, d.leash,
                            d.maxAlive, d.delay,
                            d.aiProfile,
                            d.assistMode, d.assistRange,
                            true
                    );
                    store.create(sp);
                    manager.onSpawnPointAdded(id);
                    p.sendMessage("§aCreated spawnpoint §e" + id);

                    openList(p, 0);
                } else {
                    MobSpawnPoint sp = store.get(d.editId).orElse(null);
                    if (sp == null) { p.sendMessage("§cSpawnpoint not found."); openList(p,0); return; }

                    sp.setMobId(d.mobId);
                    sp.setLevel(d.level);
                    sp.setHomeRadius(d.home);
                    sp.setLeashRadius(d.leash);
                    sp.setMaxAlive(d.maxAlive);
                    sp.setRespawnDelaySeconds(d.delay);

                    sp.setAiProfile(d.aiProfile);
                    sp.setAssistMode(d.assistMode);
                    sp.setAssistRange(d.assistRange);

                    store.upsert(sp);
                    p.sendMessage("§eSaved §f" + sp.id());

                    manager.onSpawnPointRemoved(sp.id());
                    manager.onSpawnPointAdded(sp.id());

                    openList(p, 0);
                }
                return;
            }

            if (slot == 44) { openList(p, 0); }
            return;
        }

        if (title.equals("§0Select Mob")) {
            int slot = e.getRawSlot();

            if (slot >= 0 && slot < 45) {
                ItemMeta meta = it.getItemMeta();
                if (meta == null || !meta.hasDisplayName()) return;
                String name = ChatColor.stripColor(meta.getDisplayName());
                if (name == null || name.isBlank()) return;

                Draft d = drafts.computeIfAbsent(p.getUniqueId(), k -> new Draft());
                d.mobId = name;
                reopenEdit(p, d);
                return;
            }

            if (slot == 45) {
                Draft d = drafts.computeIfAbsent(p.getUniqueId(), k -> new Draft());
                reopenEdit(p, d);
                return;
            }

            if (slot == 49) {
                input.ask(p, "Search mobId (e.g. wild)", s -> {
                    String q = s.toLowerCase(Locale.ROOT);
                    List<CustomMobType> matches = Arrays.stream(CustomMobType.values())
                            .filter(t -> t.getId().toLowerCase(Locale.ROOT).contains(q))
                            .sorted(Comparator.comparing(CustomMobType::getId))
                            .toList();

                    Inventory inv = Bukkit.createInventory(null, 54, "§0Select Mob");
                    int i = 0;
                    for (CustomMobType t : matches) {
                        if (i >= 45) break;
                        inv.setItem(i++, button(Material.ZOMBIE_SPAWN_EGG, "§a" + t.getId(), List.of("§7Click to select")));
                    }
                    inv.setItem(45, button(Material.ARROW, "§7Back", List.of("§7Back")));
                    inv.setItem(49, button(Material.OAK_SIGN, "§eSearch", List.of("§7Search via chat")));
                    fillGlassRow(inv, 45, 54);
                    p.openInventory(inv);
                });
            }
        }
    }

    // IMPORTANT FIX: reopen must NOT reload sp from store (keeps draft values from sign input)
    private void reopenEdit(Player p, Draft d) {
        if (!d.edit) {
            Inventory inv = Bukkit.createInventory(null, 45, "§0Mob Spawns §8| §aCreate");
            buildEditCreate(inv, d, false);
            p.openInventory(inv);
        } else {
            Inventory inv = Bukkit.createInventory(null, 45, "§0Mob Spawns §8| §eEdit §7" + d.editId);
            buildEditCreate(inv, d, true);
            p.openInventory(inv);
        }
    }

    private String getSort(Player p) {
        return sortMode.getOrDefault(p.getUniqueId(), SortMode.DISTANCE).name();
    }

    private void cycleSort(Player p) {
        SortMode cur = sortMode.getOrDefault(p.getUniqueId(), SortMode.DISTANCE);
        SortMode next = switch (cur) {
            case DISTANCE -> SortMode.MOBID;
            case MOBID -> SortMode.WORLD;
            case WORLD -> SortMode.ID;
            case ID -> SortMode.DISTANCE;
        };
        sortMode.put(p.getUniqueId(), next);
    }

    private List<MobSpawnPoint> getSortedPoints(Player p) {
        SortMode mode = sortMode.getOrDefault(p.getUniqueId(), SortMode.DISTANCE);

        List<MobSpawnPoint> all = new ArrayList<>(store.all());

        return switch (mode) {
            case ID -> all.stream().sorted(Comparator.comparing(MobSpawnPoint::id)).toList();
            case MOBID -> all.stream().sorted(Comparator.comparing(MobSpawnPoint::mobId).thenComparing(MobSpawnPoint::id)).toList();
            case WORLD -> all.stream().sorted(Comparator.comparing(MobSpawnPoint::worldName).thenComparing(MobSpawnPoint::id)).toList();
            case DISTANCE -> {
                Location me = p.getLocation();
                yield all.stream()
                        .filter(sp -> sp.centerOrNull() != null)
                        .sorted(Comparator.comparingDouble(sp -> {
                            Location c = sp.centerOrNull();
                            if (c == null || c.getWorld() == null || !c.getWorld().equals(me.getWorld())) return Double.MAX_VALUE;
                            return c.distanceSquared(me);
                        }))
                        .toList();
            }
        };
    }

    private ItemStack spawnItem(MobSpawnPoint sp) {
        ItemStack it = new ItemStack(Material.PIG_SPAWN_EGG);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName("§e" + sp.id() + " §7(" + sp.mobId() + " §eLv." + sp.level() + "§7)");

        Location c = sp.centerOrNull();
        String pos = (c == null) ? "?" : (c.getWorld().getName() + " " + c.getBlockX() + " " + c.getBlockY() + " " + c.getBlockZ());

        meta.setLore(List.of(
                "§7Pos: §f" + pos,
                "§7Home: §d" + fmt(sp.homeRadius()) + "  §7Leash: §5" + fmt(sp.leashRadius()),
                "§7MaxAlive: §e" + sp.maxAlive() + "  §7Delay: §e" + sp.respawnDelaySeconds() + "s",
                "§7AI: §f" + sp.aiProfile(),
                "§7Assist: §f" + sp.assistMode() + " §7(" + fmt(sp.assistRange()) + ")",
                "",
                "§aLeftClick: TP",
                "§cRightClick: Delete",
                "§eMiddleClick: Edit",
                "§8#" + sp.id()
        ));
        it.setItemMeta(meta);
        return it;
    }

    private MobSpawnPoint getPointFromItem(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        List<String> lore = it.getItemMeta().getLore();
        if (lore == null) return null;
        for (String line : lore) {
            String plain = (line == null) ? "" : ChatColor.stripColor(line);
            if (plain.startsWith("#sp_")) {
                String id = plain.substring(1);
                return store.get(id).orElse(null);
            }
        }
        return null;
    }

    private ItemStack button(Material mat, String name, List<String> lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        it.setItemMeta(meta);
        return it;
    }

    private void fillGlass(Inventory inv) {
        ItemStack glass = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta m = glass.getItemMeta();
        m.setDisplayName(" ");
        glass.setItemMeta(m);

        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null) inv.setItem(i, glass);
        }
    }

    private void fillGlassRow(Inventory inv, int from, int to) {
        ItemStack glass = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta m = glass.getItemMeta();
        m.setDisplayName(" ");
        glass.setItemMeta(m);

        for (int i = from; i < to; i++) {
            if (inv.getItem(i) == null) inv.setItem(i, glass);
        }
    }

    private String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9) return String.valueOf((int)Math.rint(v));
        return String.valueOf(Math.round(v * 10) / 10.0);
    }

    private Integer tryParseInt(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return null; }
    }

    private Double tryParseDouble(String s) {
        try { return Double.parseDouble(s.trim().replace(",", ".")); } catch (Exception e) { return null; }
    }
}
