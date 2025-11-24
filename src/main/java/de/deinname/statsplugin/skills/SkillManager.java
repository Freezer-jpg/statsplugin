package de.deinname.statsplugin.skills;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.abilities.DamageBoostState;
import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.items.ItemStatUtils;
import de.deinname.statsplugin.mana.ManaManager;
import de.deinname.statsplugin.core.PluginKeys;
import org.bukkit.Bukkit;
import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

public final class SkillManager {
    public static final String EXPLOSIVE_ARROW_TAG = "skill_explosive_arrow";

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final ManaManager mana;
    private final ItemStatKeys itemKeys;
    private final SkillTargetFilter targets;
    private final SkillDamageManager damage;
    private final SkillCooldownManager cooldowns = new SkillCooldownManager();
    private final SkillConfigLoader loader;
    private final org.bukkit.NamespacedKey templateIdKey;
    private final Map<String, Skill> skills = new LinkedHashMap<>();
    private YamlConfiguration config;
    private BukkitTask passiveTask;

    public SkillManager(JavaPlugin plugin, StatsManager stats, ManaManager mana, ItemStatKeys itemKeys,
                        SkillTargetFilter targets, SkillDamageManager damage) {
        this.plugin = plugin;
        this.stats = stats;
        this.mana = mana;
        this.itemKeys = itemKeys;
        this.targets = targets;
        this.damage = damage;
        this.loader = new SkillConfigLoader(plugin);
        this.templateIdKey = new PluginKeys(plugin).ITEM_TEMPLATE_ID;
        reload();
        passiveTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickPassives, 20L, 20L);
    }

    public void reload() {
        config = loader.load();
        skills.clear();
        register("damage_boost", SkillType.PHYSICAL, this::damageBoost);
        register("explosive_shot", SkillType.PHYSICAL, this::explosiveShot);
        register("mage_beam", SkillType.MAGIC, this::mageBeam);
        register("cleave", SkillType.PHYSICAL, this::cleave);
        register("arcane_bolt", SkillType.MAGIC, this::arcaneBolt);
        register("frost_nova", SkillType.MAGIC, this::frostNova);
        register("piercing_shot", SkillType.PHYSICAL, this::piercingShot);
        debug("migrated old ability=damage_boost");
        debug("migrated old ability=explosive_arrow");
        debug("migrated old ability=mage_beam");
    }

    public Collection<Skill> all() { return List.copyOf(skills.values()); }
    public Skill get(String id) {
        if (id == null) return null;
        String normalized = id.toLowerCase(Locale.ROOT);
        if (normalized.equals("explosive_arrow") && skills.containsKey("explosive_shot")) normalized = "explosive_shot";
        return skills.get(normalized);
    }

    public boolean cast(Player player, String skillId, SkillTrigger trigger) {
        SkillInteraction interaction = trigger == SkillTrigger.COMMAND ? SkillInteraction.COMMAND : SkillInteraction.AIR;
        return cast(new SkillCastContext(player, trigger, interaction,
                player.getInventory().getItemInMainHand(), null, null, null), skillId);
    }

    public boolean cast(SkillCastContext context, String skillId) {
        Skill skill = get(skillId);
        Player player = context.player();
        if (skill == null || !skill.enabled()) return fail(player, skillId, "disabled", null);
        SkillTrigger effectiveTrigger = effectiveTrigger(context.itemInHand(), skill);
        if (context.trigger() != SkillTrigger.COMMAND && context.trigger() != effectiveTrigger
                && context.trigger() != SkillTrigger.ITEM_ABILITY) return false;
        if (!skill.triggerConfig().allows(context.interaction())) return false;
        if (stats.getLevel(player).getLevel() < skill.requiredLevel()) {
            return fail(player, skill.id(), "required_level", "Requires Level " + skill.requiredLevel() + ".");
        }
        Integer itemLevel = ItemStatUtils.readRequiredLevel(context.itemInHand(), itemKeys);
        if (itemLevel != null && stats.getLevel(player).getLevel() < itemLevel) {
            return fail(player, skill.id(), "required_level", "Requires Level " + itemLevel + ".");
        }
        if (skill.triggerConfig().requireWeapon() && !validWeapon(context.itemInHand(), skill.requiredWeaponTypes())) {
            return fail(player, skill.id(), "invalid_weapon", "Invalid weapon.");
        }
        double manaCost = effectiveManaCost(context.itemInHand(), skill);
        double cooldownSeconds = effectiveCooldown(context.itemInHand(), skill);
        double remaining = cooldowns.remaining(player.getUniqueId(), skill.id());
        if (remaining > 0) {
            debug("cooldown player=" + player.getName() + " skill=" + skill.id() + " remaining=" + fmt(remaining));
            boolean silent = (effectiveTrigger == SkillTrigger.PASSIVE || effectiveTrigger == SkillTrigger.ALWAYS
                    || effectiveTrigger == SkillTrigger.REPLACE_ATTACK)
                    && !bool(skill.id(), "passive.showCooldownMessages", false);
            debug("fail player=" + player.getName() + " skill=" + skill.id() + " reason=cooldown silent=" + silent);
            if (!silent) player.sendMessage("§eSkill is on cooldown: " + fmt(remaining) + "s.");
            return false;
        }
        if (mana.get(player) < manaCost) {
            return fail(player, skill.id(), "not_enough_mana", "Not enough Mana.");
        }

        SkillCastResult result = skill.cast(context);
        if (!result.success()) return fail(player, skill.id(), "cast_failed", result.failureMessage());
        mana.consume(player, manaCost);
        cooldowns.start(player.getUniqueId(), skill.id(), cooldownSeconds);
        debug("cast player=" + player.getName() + " skill=" + skill.id() + " trigger=" + context.trigger()
                + " mana=" + fmt(manaCost) + " cooldown=" + fmt(cooldownSeconds));
        return true;
    }

    public boolean isMageWeapon(ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        String ability = ItemStatUtils.readAbility(item, itemKeys);
        if ("mage_beam".equalsIgnoreCase(ability)) return true;
        var meta = item.getItemMeta();
        return meta != null && meta.hasCustomModelData() && meta.getCustomModelData() == 2001;
    }

    public String itemAbility(ItemStack item) { return ItemStatUtils.readAbility(item, itemKeys); }

    public SkillTrigger effectiveTrigger(ItemStack item, Skill skill) {
        if (item != null && item.hasItemMeta() && get(itemAbility(item)) == skill) {
            String stored = item.getItemMeta().getPersistentDataContainer()
                    .get(itemKeys.ABILITY_TRIGGER, PersistentDataType.STRING);
            if (stored != null) {
                try { return SkillTrigger.valueOf(stored); }
                catch (IllegalArgumentException ignored) { }
            }
        }
        return skill.trigger();
    }

    public boolean isPassive(ItemStack item, Skill skill) {
        if (item != null && item.hasItemMeta() && get(itemAbility(item)) == skill) {
            Byte stored = item.getItemMeta().getPersistentDataContainer()
                    .get(itemKeys.ABILITY_PASSIVE, PersistentDataType.BYTE);
            if (stored != null) return stored != 0;
        }
        return skill.trigger() == SkillTrigger.PASSIVE;
    }

    public boolean requiresTarget(ItemStack item, Skill skill) {
        if (item != null && item.hasItemMeta() && get(itemAbility(item)) == skill) {
            Byte stored = item.getItemMeta().getPersistentDataContainer()
                    .get(itemKeys.ABILITY_REQUIRES_TARGET, PersistentDataType.BYTE);
            if (stored != null) return stored != 0;
        }
        return config.getBoolean("skills." + skill.id() + ".requiresTarget", false);
    }

    public Skill resolveAttackReplacement(ItemStack item) {
        Skill skill = get(itemAbility(item));
        return skill != null && skill.enabled() && effectiveTrigger(item, skill) == SkillTrigger.REPLACE_ATTACK
                ? skill : null;
    }

    public boolean replacementReady(Player player, ItemStack item, Skill skill) {
        return skill != null
                && cooldowns.remaining(player.getUniqueId(), skill.id()) <= 0
                && mana.get(player) >= effectiveManaCost(item, skill);
    }

    private double effectiveManaCost(ItemStack item, Skill skill) {
        if (get(itemAbility(item)) != skill || item == null || !item.hasItemMeta()) return skill.manaCost();
        Integer override = item.getItemMeta().getPersistentDataContainer()
                .get(itemKeys.ABILITY_MANA, PersistentDataType.INTEGER);
        return override == null ? skill.manaCost() : Math.max(0, override);
    }

    private double effectiveCooldown(ItemStack item, Skill skill) {
        if (get(itemAbility(item)) != skill || item == null || !item.hasItemMeta()) return skill.cooldownSeconds();
        Double override = item.getItemMeta().getPersistentDataContainer()
                .get(itemKeys.ABILITY_COOLDOWN, PersistentDataType.DOUBLE);
        return override == null ? skill.cooldownSeconds() : Math.max(0.0, override);
    }

    public void explodeArrow(Arrow arrow) {
        if (!arrow.getScoreboardTags().contains(EXPLOSIVE_ARROW_TAG)) return;
        if (!(arrow.getShooter() instanceof Player player)) { arrow.remove(); return; }
        Location at = arrow.getLocation();
        arrow.remove();
        at.getWorld().spawnParticle(Particle.EXPLOSION, at, 1);
        at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.0f);
        String configId = config.contains("skills.explosive_shot") ? "explosive_shot" : "explosive_arrow";
        double radius = value(configId, "explosionRadius", 3.0);
        double multiplier = value(configId, "damageMultiplier", 1.5);
        for (Entity entity : at.getWorld().getNearbyEntities(at, radius, radius, radius)) {
            if (entity instanceof LivingEntity living && targets.isValidTarget(player, living)) {
                damage.damage(player, living, stats.getStats(player).getDamage(), multiplier, "explosive_shot");
            }
        }
    }

    private SkillCastResult damageBoost(SkillCastContext context) {
        if (DamageBoostState.isActive(context.player().getUniqueId())
                && !bool("damage_boost", "refreshIfActive", false)) return SkillCastResult.fail("Skill is already active.");
        int ticks = (int) Math.max(1, value("damage_boost", "durationSeconds", 6.0) * 20.0);
        double multiplier = 1.0 + value("damage_boost", "damageBonusPercent", 50.0) / 100.0;
        DamageBoostState.activate(plugin, context.player().getUniqueId(), ticks, multiplier);
        context.player().getWorld().spawnParticle(Particle.SWEEP_ATTACK, context.player().getLocation().add(0, 1, 0), 12);
        return SkillCastResult.ok();
    }

    private SkillCastResult explosiveShot(SkillCastContext context) {
        if (context.event() instanceof EntityShootBowEvent shoot && shoot.getProjectile() instanceof Arrow arrow) {
            arrow.addScoreboardTag(EXPLOSIVE_ARROW_TAG);
            arrow.setDamage(0.0);
            return SkillCastResult.ok();
        }
        Player player = context.player();
        double speed = value("explosive_shot", "projectileSpeed", 1.4);
        double range = value("explosive_shot", "range", 24.0);
        Location origin = player.getEyeLocation().clone();
        Arrow arrow = player.launchProjectile(Arrow.class, origin.getDirection().multiply(speed));
        arrow.addScoreboardTag(EXPLOSIVE_ARROW_TAG);
        arrow.setDamage(0.0);
        arrow.setGravity(false);
        BukkitTask[] trail = new BukkitTask[1];
        trail[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!arrow.isValid() || arrow.isDead()) {
                trail[0].cancel();
                return;
            }
            arrow.getWorld().spawnParticle(Particle.FLAME, arrow.getLocation(), 5, 0.08, 0.08, 0.08, 0.01);
            arrow.getWorld().spawnParticle(Particle.CRIT, arrow.getLocation(), 2, 0.05, 0.05, 0.05, 0.0);
            if (arrow.getLocation().distanceSquared(origin) >= range * range) {
                trail[0].cancel();
                explodeArrow(arrow);
            }
        }, 1L, 1L);
        return SkillCastResult.ok();
    }

    private SkillCastResult mageBeam(SkillCastContext context) {
        double range = value("mage_beam", "range", 18.0);
        double radius = value("mage_beam", "hitRadius", 0.7);
        RayTraceResult hit = trace(context.player(), range, radius);
        drawLine(context.player().getEyeLocation().clone().add(0, -0.3, 0),
                hit == null ? null : hit.getHitPosition(), range, Particle.ENCHANT);
        if (hit == null || !(hit.getHitEntity() instanceof LivingEntity living)) return noTarget(context, "mage_beam");
        damage.damage(context.player(), living, stats.getStats(context.player()).getDamage(),
                value("mage_beam", "damageMultiplier", 1.0), "mage_beam");
        return SkillCastResult.ok();
    }

    private SkillCastResult cleave(SkillCastContext context) {
        Player player = context.player();
        double range = value("cleave", "range", 4.0);
        double halfAngle = Math.toRadians(value("cleave", "angleDegrees", 80.0) / 2.0);
        int max = integer("cleave", "maxTargets", 5);
        Vector facing = player.getEyeLocation().getDirection().setY(0).normalize();
        drawArc(player, range, Math.toDegrees(halfAngle) * 2.0);
        int hits = 0;
        for (LivingEntity target : nearbyTargets(player, range)) {
            Vector to = target.getLocation().toVector().subtract(player.getLocation().toVector()).setY(0).normalize();
            if (Math.acos(Math.max(-1, Math.min(1, facing.dot(to)))) > halfAngle) continue;
            damage.damage(player, target, stats.getStats(player).getDamage(), value("cleave", "damageMultiplier", 1.25), "cleave");
            if (++hits >= max) break;
        }
        return hits == 0 ? noTarget(context, "cleave") : SkillCastResult.ok();
    }

    private SkillCastResult arcaneBolt(SkillCastContext context) {
        double range = value("arcane_bolt", "range", 20.0);
        RayTraceResult hit = trace(context.player(), range, value("arcane_bolt", "hitRadius", 0.8));
        drawLine(context.player().getEyeLocation(), hit == null ? null : hit.getHitPosition(), range, Particle.WITCH);
        if (hit == null || !(hit.getHitEntity() instanceof LivingEntity target)) return noTarget(context, "arcane_bolt");
        damage.damage(context.player(), target, stats.getStats(context.player()).getDamage(),
                value("arcane_bolt", "damageMultiplier", 1.5), "arcane_bolt");
        target.getWorld().spawnParticle(Particle.ENCHANTED_HIT, target.getLocation().add(0, target.getHeight() / 2, 0), 16, 0.25, 0.25, 0.25, 0.05);
        return SkillCastResult.ok();
    }

    private SkillCastResult frostNova(SkillCastContext context) {
        Player player = context.player();
        double radius = value("frost_nova", "radius", 5.0);
        int hits = 0;
        drawRing(player.getLocation().add(0, 0.15, 0), radius, Particle.SNOWFLAKE, 72);
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation().add(0, 0.4, 0), 35, radius / 2, 0.2, radius / 2, 0.02);
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.8f, 0.7f);
        debugVisual("frost_nova ring radius=" + fmt(radius) + " particles=72");
        for (LivingEntity target : nearbyTargets(player, radius)) {
            damage.damage(player, target, stats.getStats(player).getDamage(), value("frost_nova", "damageMultiplier", 0.75), "frost_nova");
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                    (int) (value("frost_nova", "slowSeconds", 4.0) * 20), integer("frost_nova", "slowAmplifier", 1)));
            hits++;
        }
        return hits == 0 ? noTarget(context, "frost_nova") : SkillCastResult.ok();
    }

    private SkillCastResult piercingShot(SkillCastContext context) {
        Player player = context.player();
        double range = value("piercing_shot", "range", 25.0);
        double radius = value("piercing_shot", "hitRadius", 0.8);
        int max = integer("piercing_shot", "maxTargets", 5);
        Location start = player.getEyeLocation();
        Vector direction = start.getDirection().normalize();
        List<LivingEntity> line = nearbyTargets(player, range).stream()
                .filter(target -> distanceToLine(start.toVector(), direction, target.getLocation().add(0, target.getHeight() / 2, 0).toVector()) <= radius)
                .sorted(Comparator.comparingDouble(target -> target.getLocation().distanceSquared(start)))
                .limit(max).toList();
        drawLine(start, null, range, Particle.CRIT);
        for (LivingEntity target : line) {
            damage.damage(player, target, stats.getStats(player).getDamage(),
                    value("piercing_shot", "damageMultiplier", 1.2), "piercing_shot");
            target.getWorld().spawnParticle(Particle.CRIT, target.getLocation().add(0, target.getHeight() / 2, 0), 10, 0.2, 0.2, 0.2, 0.02);
        }
        return line.isEmpty() ? noTarget(context, "piercing_shot") : SkillCastResult.ok();
    }

    private SkillCastResult noTarget(SkillCastContext context, String skillId) {
        Skill skill = get(skillId);
        return skill != null && requiresTarget(context.itemInHand(), skill)
                ? SkillCastResult.fail(null) : SkillCastResult.ok();
    }

    private RayTraceResult trace(Player player, double range, double radius) {
        return player.getWorld().rayTrace(player.getEyeLocation(), player.getEyeLocation().getDirection(), range,
                FluidCollisionMode.NEVER, true, radius, entity -> targets.isValidTarget(player, entity));
    }

    private List<LivingEntity> nearbyTargets(Player player, double radius) {
        List<LivingEntity> result = new ArrayList<>();
        for (Entity entity : player.getWorld().getNearbyEntities(player.getLocation(), radius, radius, radius)) {
            if (entity instanceof LivingEntity living && targets.isValidTarget(player, living)) result.add(living);
        }
        result.sort(Comparator.comparingDouble(entity -> entity.getLocation().distanceSquared(player.getLocation())));
        return result;
    }

    private void drawLine(Location start, Vector hit, double range, Particle particle) {
        Vector direction = start.getDirection().normalize();
        double length = hit == null ? range : hit.distance(start.toVector());
        for (double distance = 0; distance <= length; distance += 0.35) {
            Vector at = start.toVector().add(direction.clone().multiply(distance));
            start.getWorld().spawnParticle(particle, at.getX(), at.getY(), at.getZ(), 1, 0, 0, 0, 0);
        }
    }

    private void drawArc(Player player, double range, double angleDegrees) {
        Location center = player.getLocation().add(0, 1.0, 0);
        double yaw = Math.toRadians(player.getLocation().getYaw() + 90.0);
        for (double radius = 1.0; radius <= range; radius += 0.75) {
            for (double angle = -angleDegrees / 2.0; angle <= angleDegrees / 2.0; angle += 8.0) {
                double radians = yaw + Math.toRadians(angle);
                center.getWorld().spawnParticle(Particle.SWEEP_ATTACK,
                        center.getX() + Math.cos(radians) * radius, center.getY(),
                        center.getZ() + Math.sin(radians) * radius, 1, 0, 0, 0, 0);
            }
        }
    }

    private void drawRing(Location center, double radius, Particle particle, int points) {
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2.0 * i / points;
            center.getWorld().spawnParticle(particle,
                    center.getX() + Math.cos(angle) * radius, center.getY(),
                    center.getZ() + Math.sin(angle) * radius, 1, 0, 0, 0, 0);
        }
    }

    private double distanceToLine(Vector origin, Vector direction, Vector point) {
        Vector offset = point.clone().subtract(origin);
        double projection = offset.dot(direction);
        if (projection < 0) return Double.MAX_VALUE;
        return offset.subtract(direction.clone().multiply(projection)).length();
    }

    private boolean validWeapon(ItemStack item, Set<String> types) {
        if (types.isEmpty()) return true;
        if (item == null || item.getType().isAir()) return false;
        String material = item.getType().name();
        for (String type : types) {
            String normalized = type.toUpperCase(Locale.ROOT);
            if ((normalized.equals("SWORD") && material.endsWith("_SWORD"))
                    || (normalized.equals("AXE") && material.endsWith("_AXE"))
                    || (normalized.equals("BOW") && (item.getType() == Material.BOW || customModelData(item) == 3001))
                    || (normalized.equals("CROSSBOW") && item.getType() == Material.CROSSBOW)
                    || ((normalized.equals("STAFF") || normalized.equals("WAND")) && isMageWeapon(item))) return true;
        }
        return false;
    }

    private int customModelData(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasCustomModelData()) return -1;
        return item.getItemMeta().getCustomModelData();
    }

    public Skill resolveBoundSkill(ItemStack item, SkillTrigger trigger, SkillInteraction interaction) {
        if (item == null || item.getType().isAir()) return null;
        String pdcSkill = itemAbility(item);
        Skill direct = get(pdcSkill);
        if (direct != null && !isPassive(item, direct)
                && effectiveTrigger(item, direct) == trigger && direct.triggerConfig().allows(interaction)) return direct;

        String templateId = item.hasItemMeta() ? item.getItemMeta().getPersistentDataContainer()
                .get(templateIdKey, PersistentDataType.STRING) : null;
        if (templateId != null && !templateId.isBlank()) {
            Skill template = get(config.getString("skillBindings.byTemplateId." + templateId + "." + trigger.name()));
            if (matchesTrigger(template, trigger, interaction)) return template;
        }

        String weaponType = weaponType(item);
        if (weaponType == null) return null;
        Skill weapon = get(config.getString("skillBindings.byWeaponType." + weaponType + "." + trigger.name()));
        return matchesTrigger(weapon, trigger, interaction) ? weapon : null;
    }

    public boolean shouldPreventBowMelee(ItemStack item) {
        return item != null && (item.getType() == Material.BOW || item.getType() == Material.CROSSBOW
                || customModelData(item) == 3001)
                && config.getBoolean("combat.preventBowMeleeDamage", true);
    }

    private boolean matchesTrigger(Skill skill, SkillTrigger trigger, SkillInteraction interaction) {
        return skill != null && skill.enabled() && skill.trigger() == trigger && skill.triggerConfig().allows(interaction);
    }

    private String weaponType(ItemStack item) {
        if (isMageWeapon(item)) return "STAFF";
        String material = item.getType().name();
        if (material.endsWith("_SWORD")) return "SWORD";
        if (material.endsWith("_AXE")) return "AXE";
        if (item.getType() == Material.BOW || customModelData(item) == 3001) return "BOW";
        if (item.getType() == Material.CROSSBOW) return "CROSSBOW";
        return null;
    }

    public List<String> description(Skill skill, Player player) {
        List<String> lines = new ArrayList<>();
        lines.add(skill.description());
        double multiplier = value(skill.id(), "damageMultiplier", -1);
        if (multiplier >= 0) {
            lines.add("Damage: " + fmt(multiplier * 100) + "% damage");
            if (player != null) lines.add("Estimated Damage: " + fmt(stats.getStats(player).getDamage() * multiplier));
        }
        addDescriptionValue(lines, skill.id(), "range", "Range", " blocks");
        addDescriptionValue(lines, skill.id(), "explosionRadius", "Explosion Radius", " blocks");
        addDescriptionValue(lines, skill.id(), "radius", "Radius", " blocks");
        addDescriptionValue(lines, skill.id(), "angleDegrees", "Angle", " degrees");
        addDescriptionValue(lines, skill.id(), "maxTargets", "Max Targets", "");
        addDescriptionValue(lines, skill.id(), "durationSeconds", "Duration", "s");
        addDescriptionValue(lines, skill.id(), "slowSeconds", "Slow", "s");
        lines.add("Mana Cost: " + fmt(skill.manaCost()));
        lines.add("Cooldown: " + fmt(skill.cooldownSeconds()) + "s");
        lines.add("Trigger: " + readable(skill.trigger().name()));
        if (!skill.requiredWeaponTypes().isEmpty()) lines.add("Required Weapon: " + String.join("/", skill.requiredWeaponTypes()));
        return lines;
    }

    private void addDescriptionValue(List<String> lines, String id, String path, String label, String suffix) {
        String full = "skills." + id + "." + path;
        if (config.contains(full)) lines.add(label + ": " + fmt(config.getDouble(full)) + suffix);
    }

    private String readable(String value) {
        String[] parts = value.toLowerCase(Locale.ROOT).split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    public void applyPassives(Player player) { applyPassives(player, false); }

    private void applyPassives(Player player, boolean periodic) {
        ItemStack held = player.getInventory().getItemInMainHand();
        Skill heldSkill = get(itemAbility(held));
        SkillTrigger heldTrigger = heldSkill == null ? null : effectiveTrigger(held, heldSkill);
        if (heldSkill != null && heldSkill.enabled() && heldTrigger == SkillTrigger.ALWAYS
                && !requiresTarget(held, heldSkill)) {
            long interval = Math.max(1L, config.getLong("skills." + heldSkill.id() + ".passive.tickInterval", 20L));
            if (!periodic || passiveClock % interval == 0) {
                debugPassive("apply player=" + player.getName() + " skill=" + heldSkill.id() + " itemPassive=always");
                cast(new SkillCastContext(player, SkillTrigger.ALWAYS, SkillInteraction.PASSIVE,
                        held, null, null, null), heldSkill.id());
            }
        }
        for (Skill skill : skills.values()) {
            if (!skill.enabled() || skill.trigger() != SkillTrigger.PASSIVE
                    || !bool(skill.id(), "passive.alwaysActive", false)) continue;
            long interval = Math.max(1L, config.getLong("skills." + skill.id() + ".passive.tickInterval", 20L));
            if (periodic && passiveClock % interval != 0) continue;
            debugPassive("apply player=" + player.getName() + " skill=" + skill.id() + " alwaysActive=true");
            cast(new SkillCastContext(player, SkillTrigger.PASSIVE, SkillInteraction.PASSIVE,
                    player.getInventory().getItemInMainHand(), null, null, null), skill.id());
        }
    }

    private long passiveClock;
    private void tickPassives() {
        passiveClock += 20L;
        for (Player player : Bukkit.getOnlinePlayers()) applyPassives(player, true);
    }

    private void register(String id, SkillType type, Function<SkillCastContext, SkillCastResult> executor) {
        ConfigurationSection section = config.getConfigurationSection("skills." + id);
        if (section == null) return;
        Material icon = Material.matchMaterial(section.getString("icon", "BOOK"));
        ConfigurationSection triggerSection = section.getConfigurationSection("trigger");
        String triggerRaw = triggerSection == null ? section.getString("trigger", "COMMAND")
                : triggerSection.getString("type", "COMMAND");
        SkillTrigger trigger;
        try { trigger = SkillTrigger.valueOf(triggerRaw.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ex) { trigger = SkillTrigger.COMMAND; }
        Set<String> weapons = new LinkedHashSet<>();
        List<String> configuredWeapons = triggerSection == null ? section.getStringList("requiredWeaponTypes")
                : triggerSection.getStringList("requiredWeaponTypes");
        if (configuredWeapons.isEmpty()) configuredWeapons = section.getStringList("requiredWeaponTypes");
        for (String weapon : configuredWeapons) weapons.add(weapon.toUpperCase(Locale.ROOT));
        SkillTriggerConfig triggerConfig = new SkillTriggerConfig(trigger,
                triggerSection == null || triggerSection.getBoolean("allowAir", true),
                triggerSection == null || triggerSection.getBoolean("allowBlock", true),
                triggerSection == null || triggerSection.getBoolean("allowEntity", true),
                triggerSection != null && triggerSection.getBoolean("requireWeapon", !weapons.isEmpty()),
                Set.copyOf(weapons));
        skills.put(id, new LoadedSkill(id, section.getString("displayName", id), section.getString("description", ""),
                icon == null ? Material.BOOK : icon, section.getBoolean("enabled", true),
                section.getDouble("manaCost", 0), section.getDouble("cooldownSeconds", 0),
                section.getInt("requiredLevel", 0), triggerConfig, type, executor));
    }

    private double value(String skill, String path, double fallback) { return config.getDouble("skills." + skill + "." + path, fallback); }
    private int integer(String skill, String path, int fallback) { return config.getInt("skills." + skill + "." + path, fallback); }
    private boolean bool(String skill, String path, boolean fallback) { return config.getBoolean("skills." + skill + "." + path, fallback); }
    private boolean fail(Player player, String skill, String reason, String message) {
        debug("fail player=" + player.getName() + " skill=" + skill + " reason=" + reason);
        if (message != null && !message.isBlank()) player.sendMessage(Component.text(message));
        return false;
    }
    private void debug(String message) { if (plugin.getConfig().getBoolean("debug.skills", false)) plugin.getLogger().info("[Skill] " + message); }
    public void debugTrigger(String message) { if (plugin.getConfig().getBoolean("debug.skills", false)) plugin.getLogger().info("[SkillTrigger] " + message); }
    private void debugPassive(String message) { if (plugin.getConfig().getBoolean("debug.skills", false)) plugin.getLogger().info("[SkillPassive] " + message); }
    private void debugVisual(String message) { if (plugin.getConfig().getBoolean("debug.skills", false)) plugin.getLogger().info("[SkillVisual] " + message); }
    private String fmt(double value) { return String.format(Locale.US, value < 10 ? "%.1f" : "%.0f", value); }

    private record LoadedSkill(String id, String displayName, String description, Material icon, boolean enabled,
                               double manaCost, double cooldownSeconds, int requiredLevel,
                               SkillTriggerConfig triggerConfig, SkillType type,
                               Function<SkillCastContext, SkillCastResult> executor) implements Skill {
        @Override public SkillCastResult cast(SkillCastContext context) { return executor.apply(context); }
    }
}
