package com.wepons;

import com.wepons.Weapon.Ability;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Warden;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The nine Kings SMP items inside Wepons, without the Power system: every ability has a cooldown.
 *
 * Shockwave, Afterburner, Lifestealer, Warden Battleaxe, Primal Spear, Void Hammer (weapons) and
 * Bucket of Malk, Bucket of Greed, Jumbo Rocket (charge items). All numbers are in config.yml under "kings:".
 * Projectiles are display entities moved by one task each, nothing real is spawned, nothing can be picked up.
 */
public final class KingsSet implements Listener {

    private final Wepons plugin;
    private final WeaponRegistry reg;
    private final NamespacedKey chargesKey;
    private final NamespacedKey nextKey;

    private final Map<UUID, Long> lifestealUntil = new HashMap<>();
    private final Map<UUID, Long> bloodUntil = new HashMap<>();
    private final Map<UUID, Long> heartStealUntil = new HashMap<>();
    private final Map<UUID, Long> chainUntil = new HashMap<>();
    private final Map<UUID, Long> blitzLast = new HashMap<>();
    private final Map<UUID, Integer> blitzCombo = new HashMap<>();
    private final Map<UUID, UUID> lastHitPlayer = new HashMap<>();
    private final Map<UUID, Long> lastHitTime = new HashMap<>();
    private final Map<UUID, Long> rooted = new HashMap<>();
    private final Set<UUID> fallBoosting = new HashSet<>();
    private final Set<Proj> projs = new HashSet<>();
    private final List<Steal> steals = new ArrayList<>();
    private final List<Bloom> blooms = new ArrayList<>();

    private record Steal(UUID victim, UUID attacker, AttributeModifier take, AttributeModifier give) {}

    private record Bloom(List<BlockState> old, long until) {}

    public KingsSet(Wepons plugin) {
        this.plugin = plugin;
        this.reg = plugin.registry();
        this.chargesKey = new NamespacedKey(plugin, "charges");
        this.nextKey = new NamespacedKey(plugin, "nextcharge");
    }

    // ==================================================================
    // lifecycle
    // ==================================================================

    public void start() {
        // rooted targets (Surge, Impale) cannot slide around
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            for (UUID id : new ArrayList<>(rooted.keySet())) {
                Entity en = Bukkit.getEntity(id);
                if (en == null || !en.isValid() || rooted.get(id) <= now) {
                    rooted.remove(id);
                    continue;
                }
                Vector v = en.getVelocity();
                en.setVelocity(new Vector(0, Math.min(0, v.getY()), 0));
            }
        }, 2L, 2L);

        // charge items refill, sculk patches fade
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            for (Player p : Bukkit.getOnlinePlayers()) rechargeInventory(p, now);
            for (Bloom b : new ArrayList<>(blooms)) {
                if (b.until() <= now) {
                    restore(b);
                    blooms.remove(b);
                }
            }
        }, 20L, 20L);
    }

    public void shutdown() {
        for (Proj pr : new ArrayList<>(projs)) pr.end();
        projs.clear();
        for (Bloom b : new ArrayList<>(blooms)) restore(b);
        blooms.clear();
        for (Player p : Bukkit.getOnlinePlayers()) stripSteals(p);
        steals.clear();
        rooted.clear();
    }

    // ==================================================================
    // helpers
    // ==================================================================

    private double kd(String path, double def) {
        return plugin.getConfig().getDouble("kings." + path, def);
    }

    private boolean fxOn() {
        return plugin.getConfig().getBoolean("visuals.model-animations", true);
    }

    private List<LivingEntity> enemies(Player p, Location c, double r) {
        return plugin.crazy().enemies(p, c, r);
    }

    private void hurt(Player p, LivingEntity v, double amount) {
        plugin.crazy().plainDamage(p, v, amount);
    }

    private void trueHurt(Player p, LivingEntity v, double amount) {
        plugin.crazy().trueDamage(p, v, amount);
    }

    private void root(LivingEntity le, int ticks) {
        rooted.put(le.getUniqueId(), System.currentTimeMillis() + ticks * 50L);
        le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 9, false, false, true));
        le.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, ticks, 200, false, false, false));
        le.setFreezeTicks(Math.min(140, ticks * 2));
    }

    private ItemStack modelOf(String id) {
        ItemStack s = reg.create(id);
        return s != null ? s : new ItemStack(Material.NETHERITE_SWORD);
    }

    private static Component line(String text, TextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private boolean carries(Player p, String id) {
        for (ItemStack it : p.getInventory().getContents()) {
            Weapon w = reg.of(it);
            if (w != null && w.id.equals(id)) return true;
        }
        return false;
    }

    /** The living thing nearest the crosshair within 'range' (players and mobs, never the owner). */
    private LivingEntity aimed(Player p, double range) {
        Entity t = p.getTargetEntity((int) range);
        if (t instanceof LivingEntity le && le != p) return le;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        LivingEntity best = null;
        double bestDot = 0.93;
        for (LivingEntity le : enemies(p, eye, range)) {
            Vector to = le.getBoundingBox().getCenter().toVector().subtract(eye.toVector());
            double len = to.length();
            if (len < 0.5) continue;
            double dot = to.multiply(1.0 / len).dot(dir);
            if (dot > bestDot) {
                bestDot = dot;
                best = le;
            }
        }
        return best;
    }

    // ==================================================================
    // dispatch
    // ==================================================================

    public boolean run(Player p, Weapon w, Ability a) {
        return switch (a.key()) {
            case "surge" -> surge(p);
            case "shockwave_arm" -> armShockwave(p);
            case "spitfire" -> spitfire(p);
            case "blazingshuriken" -> shuriken(p);
            case "swordthrow" -> swordThrow(p);
            case "lifesteal" -> armTimed(p, lifestealUntil, "lifesteal.seconds", 8, "Lifesteal", Particle.DAMAGE_INDICATOR);
            case "bloodthirsty" -> armTimed(p, bloodUntil, "bloodthirsty.seconds", 15, "Bloodthirsty", Particle.CRIMSON_SPORE);
            case "heartsteal" -> armTimed(p, heartStealUntil, "heartsteal.arm-seconds", 10, "Heart Steal", Particle.HEART);
            case "sensor" -> sensor(p);
            case "groundpound" -> groundPound(p);
            case "spearthrow" -> spearThrow(p);
            case "vines" -> vines(p);
            case "hammertoss" -> hammerToss(p);
            case "recall" -> recall(p);
            case "peekaboo" -> peekaboo(p);
            default -> false;
        };
    }

    // ==================================================================
    // projectile engine
    // ==================================================================

    private interface End {
        /** hit == null: wall or out of range. Return true to end the projectile. */
        boolean on(Proj pr, Location at, LivingEntity hit);
    }

    private final class Proj extends BukkitRunnable {
        final Player owner;
        final List<ItemDisplay> parts = new ArrayList<>();
        final Location pos;
        final Vector vel;
        final double gravity;
        final double radius;
        final double speed;
        final int maxTicks;
        final Particle trail;
        final float scale;
        final float spin;
        final boolean star;
        final End cb;
        final Set<UUID> ignore = new HashSet<>();
        LivingEntity homing;
        boolean returning;
        boolean done;
        int ticks;
        float angle;

        Proj(Player owner, ItemStack model, boolean star, float scale, float spin, Location from, Vector vel,
             double gravity, double radius, int maxTicks, Particle trail, End cb) {
            this.owner = owner;
            this.star = star;
            this.scale = scale;
            this.spin = spin;
            this.pos = from.clone();
            this.vel = vel;
            this.speed = vel.length();
            this.gravity = gravity;
            this.radius = radius;
            this.maxTicks = maxTicks;
            this.trail = trail;
            this.cb = cb;
            int n = star ? 4 : 1;
            for (int i = 0; i < n; i++) {
                ItemDisplay d = plugin.customFx().item(from, model, scale);
                d.setTeleportDuration(1);
                parts.add(d);
            }
            projs.add(this);
        }

        void end() {
            if (done) return;
            done = true;
            projs.remove(this);
            try {
                cancel();
            } catch (IllegalStateException ignored) {
                // never scheduled
            }
            for (ItemDisplay d : parts) plugin.customFx().kill(d);
        }

        private LivingEntity firstHit() {
            for (Entity en : pos.getWorld().getNearbyEntities(pos, radius, radius, radius)) {
                if (!(en instanceof LivingEntity le) || le == owner || le.isDead() || !le.isValid()) continue;
                if (le instanceof org.bukkit.entity.ArmorStand) continue;
                if (le instanceof Player pl && pl.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
                if (ignore.contains(le.getUniqueId())) continue;
                if (!enemies(owner, pos, radius + 1.5).contains(le)) continue;
                return le;
            }
            return null;
        }

        private void visual() {
            Vector dir = vel.lengthSquared() > 1.0E-6 ? vel.clone().normalize() : new Vector(0, 1, 0);
            angle += spin;
            if (!star) {
                ItemDisplay d = parts.get(0);
                Location at = pos.clone();
                at.setDirection(dir);
                d.teleport(at);
                Quaternionf base = new Quaternionf().rotateX((float) Math.toRadians(90));
                Quaternionf r = new Quaternionf().rotateY((float) Math.toRadians(angle));
                plugin.customFx().morph(d, 1, new Transformation(new Vector3f(), base, new Vector3f(scale, scale, scale), r));
                return;
            }
            Vector ref = Math.abs(dir.getY()) < 0.95 ? new Vector(0, 1, 0) : new Vector(1, 0, 0);
            Vector u = dir.clone().crossProduct(ref).normalize();
            Vector v = dir.clone().crossProduct(u).normalize();
            for (int i = 0; i < parts.size(); i++) {
                double ang = Math.toRadians(angle + i * 90.0);
                Vector radial = u.clone().multiply(Math.cos(ang)).add(v.clone().multiply(Math.sin(ang)));
                ItemDisplay d = parts.get(i);
                d.teleport(pos.clone().add(radial.clone().multiply(0.7)));
                Quaternionf q = new Quaternionf().rotationTo(new Vector3f(0, 1, 0),
                        new Vector3f((float) radial.getX(), (float) radial.getY(), (float) radial.getZ()));
                plugin.customFx().morph(d, 1, new Transformation(new Vector3f(), q, new Vector3f(scale, scale, scale), new Quaternionf()));
            }
        }

        @Override
        public void run() {
            if (done) {
                cancel();
                return;
            }
            if (!owner.isOnline()) {
                end();
                return;
            }
            if (returning) {
                Vector to = owner.getEyeLocation().subtract(0, 0.3, 0).toVector().subtract(pos.toVector());
                if (to.lengthSquared() < 2.25 || ++ticks > maxTicks + 120) {
                    end();
                    return;
                }
                vel.copy(to.normalize().multiply(Math.max(1.2, speed)));
                pos.add(vel);
                if (trail != null) pos.getWorld().spawnParticle(trail, pos, 2, 0.05, 0.05, 0.05, 0.0);
                visual();
                return;
            }
            if (homing != null && homing.isValid() && !homing.isDead()) {
                Vector want = homing.getBoundingBox().getCenter().toVector().subtract(pos.toVector());
                if (want.lengthSquared() > 1.0E-6) {
                    Vector mix = vel.clone().multiply(0.65).add(want.normalize().multiply(speed * 0.35));
                    if (mix.lengthSquared() > 1.0E-6) vel.copy(mix.normalize().multiply(speed));
                }
            }
            int steps = Math.max(1, (int) Math.ceil(vel.length() / 0.4));
            Vector step = vel.clone().multiply(1.0 / steps);
            for (int i = 0; i < steps; i++) {
                pos.add(step);
                if (!pos.getBlock().isPassable()) {
                    pos.subtract(step);
                    if (cb.on(this, pos.clone(), null)) {
                        end();
                        return;
                    }
                    if (!returning) {
                        end();
                        return;
                    }
                    break;
                }
                LivingEntity hit = firstHit();
                if (hit != null) {
                    ignore.add(hit.getUniqueId());
                    if (cb.on(this, pos.clone(), hit)) {
                        end();
                        return;
                    }
                }
            }
            if (returning) {
                visual();
                return;
            }
            vel.setY(vel.getY() - gravity);
            if (trail != null) pos.getWorld().spawnParticle(trail, pos, 2, 0.05, 0.05, 0.05, 0.0);
            visual();
            if (++ticks >= maxTicks) {
                if (cb.on(this, pos.clone(), null)) {
                    end();
                    return;
                }
                if (!returning) end();
            }
        }
    }

    private Proj launch(Player p, ItemStack model, boolean star, float scale, float spin, Vector vel, double gravity,
                        double radius, int maxTicks, Particle trail, End cb) {
        Location from = p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(0.8)).subtract(0, 0.25, 0);
        Proj pr = new Proj(p, model, star, scale, spin, from, vel, gravity, radius, maxTicks, trail, cb);
        pr.runTaskTimer(plugin, 1L, 1L);
        return pr;
    }

    // ==================================================================
    // Shockwave (mace)
    // ==================================================================

    private boolean surge(Player p) {
        Vector look = p.getLocation().getDirection().multiply(0.3);
        p.setVelocity(new Vector(look.getX(), 1.35, look.getZ()));
        plugin.crazy().noFall(p, 4000);
        World w = p.getWorld();
        Location at = p.getLocation();
        double radius = kd("surge.radius", 5);
        int ticks = (int) kd("surge.freeze-ticks", 40);
        w.playSound(at, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 0.7f);
        w.playSound(at, Sound.ENTITY_BREEZE_WIND_BURST, 1f, 0.9f);
        w.spawnParticle(Particle.SNOWFLAKE, at.clone().add(0, 1, 0), 60, radius / 2, 0.8, radius / 2, 0.05);
        for (LivingEntity le : enemies(p, at.clone().add(0, 1, 0), radius)) {
            root(le, ticks);
            w.spawnParticle(Particle.SNOWFLAKE, le.getLocation().add(0, 1, 0), 15, 0.3, 0.6, 0.3, 0.02);
        }
        if (fxOn()) plugin.displays().groundRing(at, radius, Material.PACKED_ICE, 34, 16, 24);
        return true;
    }

    private boolean armShockwave(Player p) {
        long secs = (long) kd("shockwave.seconds", 15);
        chainUntil.put(p.getUniqueId(), System.currentTimeMillis() + secs * 1000L);
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 1.6f);
        w.spawnParticle(Particle.ELECTRIC_SPARK, p.getLocation().add(0, 1, 0), 50, 0.5, 0.9, 0.5, 0.2);
        p.sendActionBar(Component.text("Next smash chains lightning", NamedTextColor.YELLOW));
        return true;
    }

    private void smash(Player p, LivingEntity victim) {
        if (p.getFallDistance() <= 1.5f || p.isGliding()) return;
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        int combo = (now - blitzLast.getOrDefault(id, 0L) < 8000L) ? Math.min(5, blitzCombo.getOrDefault(id, 0) + 1) : 1;
        blitzCombo.put(id, combo);
        blitzLast.put(id, now);

        // Blitz: launched higher with every smash, heavier momentum on the way down
        final double up = 0.85 + 0.22 * combo;
        final double push = kd("blitz.push", 0.15) * combo;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            Vector look = p.getLocation().getDirection().setY(0);
            if (look.lengthSquared() > 1.0E-4) look.normalize().multiply(push);
            p.setVelocity(new Vector(look.getX(), up, look.getZ()));
            fallBoost(p);
        }, 1L);

        World w = victim.getWorld();
        Location at = victim.getLocation();

        // Detonate: the smash explodes
        double dmg = kd("detonate.damage", 6);
        w.spawnParticle(Particle.EXPLOSION, at.clone().add(0, 0.5, 0), 3, 0.6, 0.3, 0.6, 0);
        w.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1f, 1.1f);
        for (LivingEntity le : enemies(p, at.clone().add(0, 0.5, 0), 4.0)) {
            if (le == victim) continue;
            hurt(p, le, dmg);
            Vector kb = le.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (kb.lengthSquared() > 1.0E-4) le.setVelocity(kb.normalize().multiply(0.8).setY(0.4));
        }
        if (fxOn()) plugin.displays().groundRing(at, 4.0, Material.ORANGE_CONCRETE, 30, 12, 20);

        // Shockwave: chain lightning
        Long armed = chainUntil.get(id);
        if (armed != null && armed > now) {
            chainUntil.remove(id);
            chainLightning(p, victim);
        }
    }

    private void fallBoost(Player p) {
        if (!fallBoosting.add(p.getUniqueId())) return;
        final double max = kd("blitz.max-fall-speed", 1.4);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead() || t++ > 160 || (t > 6 && p.isOnGround()) || p.isGliding()) {
                    fallBoosting.remove(p.getUniqueId());
                    cancel();
                    return;
                }
                plugin.crazy().noFall(p, 1500);
                Vector v = p.getVelocity();
                if (v.getY() < -0.1) p.setVelocity(new Vector(v.getX(), Math.max(-max, v.getY() * 1.1), v.getZ()));
            }
        }.runTaskTimer(plugin, 2L, 1L);
    }

    private void chainLightning(Player p, LivingEntity first) {
        double dmg = kd("shockwave.chain-damage", 6);
        int jumps = (int) kd("shockwave.chain-jumps", 4);
        double range = kd("shockwave.chain-range", 7);
        Set<UUID> hit = new HashSet<>();
        hit.add(first.getUniqueId());
        LivingEntity cur = first;
        World w = first.getWorld();
        w.strikeLightningEffect(first.getLocation());
        for (int i = 0; i < jumps; i++) {
            LivingEntity next = null;
            double bd = range * range;
            for (LivingEntity le : enemies(p, cur.getLocation(), range)) {
                if (hit.contains(le.getUniqueId())) continue;
                double d = le.getLocation().distanceSquared(cur.getLocation());
                if (d < bd) {
                    bd = d;
                    next = le;
                }
            }
            if (next == null) break;
            hit.add(next.getUniqueId());
            Location a = cur.getLocation().add(0, 1, 0);
            Location b = next.getLocation().add(0, 1, 0);
            Vector dv = b.toVector().subtract(a.toVector());
            double len = dv.length();
            if (len > 0.1) {
                dv.normalize();
                for (double d = 0; d < len; d += 0.4) w.spawnParticle(Particle.ELECTRIC_SPARK, a.clone().add(dv.clone().multiply(d)), 2, 0.05, 0.05, 0.05, 0);
            }
            w.strikeLightningEffect(next.getLocation());
            hurt(p, next, dmg);
            cur = next;
        }
    }

    // ==================================================================
    // Afterburner (sword)
    // ==================================================================

    private boolean spitfire(Player p) {
        LivingEntity target = aimed(p, kd("spitfire.range", 40));
        double dmg = kd("spitfire.damage", 6);
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1f, 0.7f);
        Proj pr = launch(p, new ItemStack(Material.MAGMA_BLOCK), false, 0.7f, 18f, p.getEyeLocation().getDirection().multiply(1.1),
                0.0, 1.0, 70, Particle.FLAME, (sh, at, hit) -> {
                    at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.4f);
                    at.getWorld().spawnParticle(Particle.LAVA, at, 20, 0.4, 0.4, 0.4, 0);
                    at.getWorld().spawnParticle(Particle.FLAME, at, 30, 0.4, 0.4, 0.4, 0.05);
                    if (hit != null) {
                        hurt(p, hit, dmg);
                        hit.setFireTicks(100);
                    }
                    return true;
                });
        pr.homing = target;
        return true;
    }

    private void ignite(Player owner, LivingEntity v, int ticks) {
        v.setFireTicks(ticks);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!v.isValid() || v.isDead() || t >= ticks) {
                    cancel();
                    return;
                }
                v.setFireTicks(Math.max(v.getFireTicks(), 20));
                if (t % 10 == 0) trueHurt(owner, v, 1.0);   // burns through Fire Resistance
                t++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private boolean shuriken(Player p) {
        double dmg = kd("shuriken.damage", 7);
        int life = (int) (kd("shuriken.range", 24) / 1.3);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_TRIDENT_THROW, 1f, 0.6f);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_FIRECHARGE_USE, 1f, 0.8f);
        launch(p, modelOf("afterburner"), true, 1.0f, 38f, p.getEyeLocation().getDirection().multiply(1.3),
                0.0, 1.3, life, Particle.FLAME, (sh, at, hit) -> {
                    if (hit == null) {
                        sh.returning = true;     // a miss flies back to the thrower
                        return false;
                    }
                    at.getWorld().playSound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.7f);
                    at.getWorld().spawnParticle(Particle.FLAME, at, 30, 0.4, 0.5, 0.4, 0.05);
                    hurt(p, hit, dmg);
                    ignite(p, hit, 80);
                    return true;
                });
        return true;
    }

    private boolean swordThrow(Player p) {
        double dmg = kd("swordthrow.damage", 7);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_TRIDENT_THROW, 1f, 0.8f);
        launch(p, modelOf("afterburner"), false, 2.0f, 30f, p.getEyeLocation().getDirection().multiply(1.5),
                0.02, 1.0, 40, Particle.FLAME, (sh, at, hit) -> {
                    at.getWorld().spawnParticle(Particle.FLAME, at, 25, 0.3, 0.3, 0.3, 0.05);
                    at.getWorld().playSound(at, Sound.ITEM_FIRECHARGE_USE, 1f, 1.0f);
                    if (hit != null) {
                        hurt(p, hit, dmg);
                        hit.removePotionEffect(PotionEffectType.FIRE_RESISTANCE);   // burns away Fire Resistance
                        hit.setFireTicks(120);
                    }
                    return true;
                });
        return true;
    }

    // ==================================================================
    // Lifestealer (sword)
    // ==================================================================

    private boolean armTimed(Player p, Map<UUID, Long> map, String cfg, int def, String name, Particle part) {
        long secs = (long) kd(cfg, def);
        map.put(p.getUniqueId(), System.currentTimeMillis() + secs * 1000L);
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.ENTITY_WITCH_DRINK, 1f, 0.6f);
        w.spawnParticle(part, p.getLocation().add(0, 1, 0), 30, 0.5, 0.9, 0.5, 0.05);
        if (fxOn()) {
            plugin.displays().helix(p, new Material[]{Material.RED_CONCRETE, Material.REDSTONE_BLOCK, Material.CRIMSON_NYLIUM}, (int) (secs * 20));
        }
        p.sendActionBar(Component.text(name + " active for " + secs + "s", NamedTextColor.RED));
        return true;
    }

    private boolean active(Map<UUID, Long> map, UUID id) {
        Long until = map.get(id);
        return until != null && until > System.currentTimeMillis();
    }

    private void lifeHit(Player p, LivingEntity v, EntityDamageByEntityEvent e) {
        UUID id = p.getUniqueId();
        if (active(lifestealUntil, id)) {
            AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
            double cap = max != null ? max.getValue() : 20.0;
            double heal = e.getFinalDamage() * kd("lifesteal.ratio", 1.0);
            p.setHealth(Math.min(cap, p.getHealth() + heal));
            p.getWorld().spawnParticle(Particle.HEART, p.getLocation().add(0, 1.8, 0), 3, 0.3, 0.2, 0.3, 0);
        }
        // Venom: some hits inflict a random negative effect
        if (ThreadLocalRandom.current().nextDouble() < kd("venom.chance", 0.3)) {
            PotionEffectType[] pool = {PotionEffectType.POISON, PotionEffectType.WITHER, PotionEffectType.SLOWNESS,
                    PotionEffectType.WEAKNESS, PotionEffectType.BLINDNESS, PotionEffectType.NAUSEA,
                    PotionEffectType.HUNGER, PotionEffectType.MINING_FATIGUE};
            PotionEffectType t = pool[ThreadLocalRandom.current().nextInt(pool.length)];
            v.addPotionEffect(new PotionEffect(t, 120, 0, false, true, true));
            v.getWorld().spawnParticle(Particle.DUST, v.getLocation().add(0, 1, 0), 12, 0.3, 0.6, 0.3, 0,
                    new Particle.DustOptions(Color.fromRGB(120, 20, 160), 1.2f));
        }
        if (!(v instanceof Player victim) || victim == p) return;
        if (active(heartStealUntil, id)) {
            heartStealUntil.remove(id);
            steal(p, victim, kd("heartsteal.hearts", 2) * 2.0, (int) kd("heartsteal.seconds", 300));
        } else if (active(bloodUntil, id)) {
            steal(p, victim, 1.0, (int) kd("bloodthirsty.steal-seconds", 120));
        }
    }

    private void steal(Player attacker, Player victim, double hp, int seconds) {
        AttributeInstance va = victim.getAttribute(Attribute.MAX_HEALTH);
        AttributeInstance aa = attacker.getAttribute(Attribute.MAX_HEALTH);
        if (va == null || aa == null) return;
        double take = Math.min(hp, Math.max(0.0, va.getValue() - 4.0));   // never below two hearts
        if (take <= 0) return;
        double borrowed = 0;
        for (Steal s : steals) if (s.attacker().equals(attacker.getUniqueId())) borrowed += s.give().getAmount();
        double give = Math.min(take, Math.max(0.0, kd("max-borrowed-hearts", 10) * 2.0 - borrowed));

        String tag = UUID.randomUUID().toString().replace("-", "");
        AttributeModifier mt = new AttributeModifier(new NamespacedKey(plugin, "steal_t_" + tag), -take, AttributeModifier.Operation.ADD_NUMBER);
        AttributeModifier mg = new AttributeModifier(new NamespacedKey(plugin, "steal_g_" + tag), give, AttributeModifier.Operation.ADD_NUMBER);
        va.addModifier(mt);
        aa.addModifier(mg);
        if (give > 0) attacker.setHealth(Math.min(aa.getValue(), attacker.getHealth() + give));
        Steal s = new Steal(victim.getUniqueId(), attacker.getUniqueId(), mt, mg);
        steals.add(s);
        victim.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, victim.getLocation().add(0, 1.2, 0), 6, 0.3, 0.4, 0.3, 0);
        victim.sendActionBar(Component.text("A heart was stolen", NamedTextColor.DARK_RED));
        Bukkit.getScheduler().runTaskLater(plugin, () -> endSteal(s), seconds * 20L);
    }

    private void endSteal(Steal s) {
        if (!steals.remove(s)) return;
        Player v = Bukkit.getPlayer(s.victim());
        Player a = Bukkit.getPlayer(s.attacker());
        if (v != null) {
            AttributeInstance in = v.getAttribute(Attribute.MAX_HEALTH);
            if (in != null) in.removeModifier(s.take());
        }
        if (a != null) {
            AttributeInstance in = a.getAttribute(Attribute.MAX_HEALTH);
            if (in != null) in.removeModifier(s.give());
        }
    }

    /** Leftover steal modifiers (server restart, crash) never stay on a player. */
    private void stripSteals(Player p) {
        AttributeInstance in = p.getAttribute(Attribute.MAX_HEALTH);
        if (in == null) return;
        for (AttributeModifier m : new ArrayList<>(in.getModifiers())) {
            NamespacedKey k = m.getKey();
            if (k.getNamespace().equals(plugin.getName().toLowerCase(java.util.Locale.ROOT)) && k.getKey().startsWith("steal_")) {
                in.removeModifier(m);
            }
        }
    }

    // ==================================================================
    // Warden Battleaxe (axe)
    // ==================================================================

    private boolean sensor(Player p) {
        double radius = kd("sensor.radius", 32);
        int ticks = (int) (kd("sensor.seconds", 10) * 20);
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.ENTITY_WARDEN_NEARBY_CLOSE, 1f, 1.0f);
        w.playSound(p.getLocation(), Sound.BLOCK_SCULK_SENSOR_CLICKING, 1f, 0.8f);
        w.spawnParticle(Particle.SCULK_CHARGE_POP, p.getLocation().add(0, 2, 0), 20, 0.4, 0.3, 0.4, 0.02);
        for (LivingEntity le : enemies(p, p.getLocation(), radius)) {
            le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0, false, false, true));
            w.spawnParticle(Particle.SCULK_SOUL, le.getLocation().add(0, 1, 0), 6, 0.3, 0.5, 0.3, 0.02);
        }
        if (fxOn()) {
            plugin.customFx().followItem(p, new ItemStack(Material.CALIBRATED_SCULK_SENSOR), 0.9f, 2.0, ticks, 0f,
                    () -> p.isOnline() && !p.isDead());
        }
        return true;
    }

    private boolean groundPound(Player p) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        World w = p.getWorld();
        double range = kd("groundpound.range", 18);
        double dmg = kd("groundpound.damage", 7);
        double fling = kd("groundpound.fling", 2.2);
        for (double d = 1; d <= range; d += 0.6) {
            Location pt = eye.clone().add(dir.clone().multiply(d));
            if (!pt.getBlock().isPassable()) {
                range = d;
                break;
            }
            if (((int) (d / 0.6)) % 3 == 0) w.spawnParticle(Particle.SONIC_BOOM, pt, 1, 0, 0, 0, 0);
            w.spawnParticle(Particle.SCULK_SOUL, pt, 1, 0.1, 0.1, 0.1, 0.01);
        }
        w.playSound(eye, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.4f, 1.0f);
        Vector origin = eye.toVector();
        for (LivingEntity le : enemies(p, eye.clone().add(dir.clone().multiply(range / 2.0)), range / 2.0 + 2.0)) {
            Vector to = le.getBoundingBox().getCenter().toVector().subtract(origin);
            double t = to.dot(dir);
            if (t < 0 || t > range) continue;
            double off = to.clone().subtract(dir.clone().multiply(t)).length();
            if (off > 1.8) continue;
            trueHurt(p, le, dmg);   // pierces armor
            Vector flat = dir.clone().setY(0);
            if (flat.lengthSquared() < 1.0E-4) flat = new Vector(0, 0, 0);
            else flat.normalize().multiply(fling);
            le.setVelocity(flat.setY(0.7));
            w.spawnParticle(Particle.SCULK_CHARGE_POP, le.getLocation().add(0, 1, 0), 15, 0.3, 0.5, 0.3, 0.02);
        }
        if (fxOn()) {
            plugin.displays().groundRing(p.getLocation(), 3.0, Material.SCULK, 30, 10, 18);
            plugin.displays().tumbleCubes(eye.clone().add(dir.clone().multiply(1.5)), Material.CYAN_STAINED_GLASS, 6, 1.1f, 18);
        }
        return true;
    }

    private void bloom(Player killer, Location at) {
        int radius = (int) kd("sculkbloom.radius", 3);
        long until = System.currentTimeMillis() + (long) (kd("sculkbloom.seconds", 60) * 1000);
        World w = at.getWorld();
        List<BlockState> old = new ArrayList<>();
        Set<Material> ok = Set.of(Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT, Material.PODZOL, Material.MYCELIUM,
                Material.STONE, Material.DEEPSLATE, Material.SAND, Material.RED_SAND, Material.GRAVEL, Material.NETHERRACK,
                Material.SNOW_BLOCK, Material.ANDESITE, Material.DIORITE, Material.GRANITE, Material.TUFF, Material.MOSS_BLOCK);
        Block centre = null;
        List<Block> placed = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius) continue;
                Block ground = null;
                for (int dy = 2; dy >= -3; dy--) {
                    Block b = at.clone().add(dx, dy, dz).getBlock();
                    if (ok.contains(b.getType()) && b.getRelative(0, 1, 0).isPassable() && !(b.getState() instanceof TileState)) {
                        ground = b;
                        break;
                    }
                }
                if (ground == null) continue;
                old.add(ground.getState());
                ground.setType(Material.SCULK, false);
                placed.add(ground);
                if (dx == 0 && dz == 0) centre = ground;
            }
        }
        if (placed.isEmpty()) return;
        if (centre == null) centre = placed.get(0);
        Block catalyst = centre.getRelative(0, 1, 0);
        if (catalyst.getType().isAir()) {
            old.add(catalyst.getState());
            catalyst.setType(Material.SCULK_CATALYST, false);
        }
        for (Block b : placed) {
            if (b.equals(centre)) continue;
            Block above = b.getRelative(0, 1, 0);
            if (above.getType().isAir() && placed.indexOf(b) == placed.size() - 1) {
                old.add(above.getState());
                above.setType(Material.SCULK_SENSOR, false);
            }
        }
        blooms.add(new Bloom(old, until));
        w.playSound(at, Sound.BLOCK_SCULK_CATALYST_BLOOM, 1f, 1f);
        w.spawnParticle(Particle.SCULK_SOUL, at.clone().add(0, 0.5, 0), 25, radius / 2.0, 0.3, radius / 2.0, 0.03);
    }

    private void restore(Bloom b) {
        for (int i = b.old().size() - 1; i >= 0; i--) b.old().get(i).update(true, false);
    }

    // ==================================================================
    // Primal Spear
    // ==================================================================

    private boolean spearThrow(Player p) {
        double dmg = kd("spear.throw-damage", 8);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_TRIDENT_THROW, 1f, 0.8f);
        launch(p, modelOf("primal_spear"), false, 2.2f, 0f, p.getEyeLocation().getDirection().multiply(1.7),
                0.03, 1.0, 40, Particle.HAPPY_VILLAGER, (sh, at, hit) -> {
                    World w = at.getWorld();
                    w.playSound(at, Sound.ITEM_TRIDENT_HIT, 1f, 0.9f);
                    if (hit == null) return true;
                    hurt(p, hit, dmg);
                    hit.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 1, false, true, true));
                    impale(p, hit, sh.vel.clone());
                    return true;
                });
        return true;
    }

    /** Impale: the spear pins the target in place and it bleeds. */
    private void impale(Player p, LivingEntity v, Vector dir) {
        int ticks = (int) kd("impale.ticks", 40);
        double bleed = kd("impale.bleed-damage", 1.5);
        root(v, ticks);
        ItemDisplay stuck = null;
        if (fxOn()) {
            Location at = v.getLocation().add(0, v.getHeight() * 0.6, 0);
            if (dir.lengthSquared() > 1.0E-6) at.setDirection(dir);
            stuck = plugin.customFx().item(at, modelOf("primal_spear"), 2.0f);
        }
        final ItemDisplay spear = stuck;
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!v.isValid() || v.isDead() || t >= ticks) {
                    if (spear != null) plugin.customFx().kill(spear);
                    cancel();
                    return;
                }
                if (spear != null && spear.isValid()) {
                    Location at = v.getLocation().add(0, v.getHeight() * 0.6, 0);
                    at.setDirection(dir);
                    spear.teleport(at);
                }
                if (t % 20 == 10) {
                    trueHurt(p, v, bleed);
                    v.getWorld().spawnParticle(Particle.DUST, v.getLocation().add(0, 1, 0), 12, 0.25, 0.5, 0.25, 0,
                            new Particle.DustOptions(Color.fromRGB(150, 0, 0), 1.3f));
                }
                t++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private boolean vines(Player p) {
        LivingEntity target = aimed(p, kd("vines.range", 24));
        if (target == null) {
            p.sendActionBar(Component.text("No target in sight", NamedTextColor.GRAY));
            return false;
        }
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.BLOCK_GRASS_BREAK, 1f, 0.6f);
        w.playSound(target.getLocation(), Sound.BLOCK_VINE_BREAK, 1f, 0.8f);
        if (fxOn() && target.isValid()) plugin.displays().rope(p, target, Material.GREEN_CONCRETE, 24);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || !target.isValid() || target.isDead() || t++ > 24) {
                    cancel();
                    return;
                }
                Location a = p.getEyeLocation().subtract(0, 0.4, 0);
                Location b = target.getLocation().add(0, target.getHeight() * 0.6, 0);
                Vector dv = b.toVector().subtract(a.toVector());
                double len = dv.length();
                if (len > 0.1) {
                    Vector n = dv.clone().normalize();
                    for (double d = 0; d < len; d += 0.5) {
                        w.spawnParticle(Particle.DUST, a.clone().add(n.clone().multiply(d)), 1, 0, 0, 0, 0,
                                new Particle.DustOptions(Color.fromRGB(90, 200, 60), 0.9f));
                    }
                }
                Vector pull = p.getLocation().toVector().subtract(target.getLocation().toVector());
                if (pull.length() <= 2.4) {
                    cancel();
                    return;
                }
                target.setVelocity(pull.normalize().multiply(1.0).setY(0.12));
            }
        }.runTaskTimer(plugin, 1L, 1L);
        return true;
    }

    // ==================================================================
    // Void Hammer
    // ==================================================================

    private boolean hammerToss(Player p) {
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.ITEM_TRIDENT_THROW, 1f, 0.5f);
        launch(p, modelOf("void_hammer"), false, 2.2f, 24f, p.getEyeLocation().getDirection().multiply(1.7),
                0.025, 1.0, 50, Particle.PORTAL, (sh, at, hit) -> {
                    Location dest = hit != null ? hit.getLocation() : at.clone();
                    if (hit != null) hurt(p, hit, kd("hammertoss.damage", 4));
                    teleportSafe(p, dest);
                    return true;
                });
        return true;
    }

    private void teleportSafe(Player p, Location dest) {
        Location to = dest.clone();
        for (int i = 0; i < 4; i++) {
            if (to.getBlock().isPassable() && to.clone().add(0, 1, 0).getBlock().isPassable()) break;
            to.add(0, 1, 0);
        }
        to.setYaw(p.getLocation().getYaw());
        to.setPitch(p.getLocation().getPitch());
        World w = p.getWorld();
        w.spawnParticle(Particle.PORTAL, p.getLocation().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.3);
        w.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.0f);
        p.teleport(to);
        p.setFallDistance(0f);
        to.getWorld().spawnParticle(Particle.PORTAL, to.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.3);
        to.getWorld().playSound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.3f);
    }

    private boolean recall(Player p) {
        UUID id = lastHitPlayer.get(p.getUniqueId());
        Long when = lastHitTime.get(p.getUniqueId());
        Player v = id == null ? null : Bukkit.getPlayer(id);
        if (v == null || !v.isOnline() || v.isDead() || when == null || System.currentTimeMillis() - when > 60_000L
                || !v.getWorld().equals(p.getWorld())) {
            p.sendActionBar(Component.text("No player to recall", NamedTextColor.GRAY));
            return false;
        }
        Location to = p.getLocation().add(p.getLocation().getDirection().setY(0).multiply(2.0));
        if (!to.getBlock().isPassable()) to = p.getLocation();
        v.getWorld().spawnParticle(Particle.PORTAL, v.getLocation().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.3);
        v.teleport(to);
        to.getWorld().spawnParticle(Particle.PORTAL, to.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.3);
        to.getWorld().playSound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.8f);
        v.sendActionBar(Component.text("You were recalled", NamedTextColor.DARK_PURPLE));
        return true;
    }

    private boolean peekaboo(Player p) {
        LivingEntity target = aimed(p, kd("peekaboo.range", 60));
        if (target == null) {
            p.sendActionBar(Component.text("No target in sight", NamedTextColor.GRAY));
            return false;
        }
        Location base = target.getLocation();
        int height = 0;
        for (int h = 1; h <= 7; h++) {
            if (!base.clone().add(0, h, 0).getBlock().isPassable()) break;
            height = h;
        }
        if (height < 2) {
            p.sendActionBar(Component.text("No room above the target", NamedTextColor.GRAY));
            return false;
        }
        final int fall = height;
        Location to = base.clone().add(0, height, 0);
        to.setYaw(p.getLocation().getYaw());
        to.setPitch(90f);
        p.getWorld().spawnParticle(Particle.PORTAL, p.getLocation().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.3);
        p.teleport(to);
        to.getWorld().playSound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.5f);
        to.getWorld().spawnParticle(Particle.PORTAL, to.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.3);
        // fall distance so the mace smash lands hard
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) p.setFallDistance((float) fall);
        }, 1L);
        return true;
    }

    // ==================================================================
    // Charge items: Bucket of Malk, Bucket of Greed, Jumbo Rocket
    // ==================================================================

    private int maxCharges(String id) {
        return switch (id) {
            case "bucket_of_malk" -> (int) kd("bucket_of_malk.max-charges", 3);
            case "bucket_of_greed" -> (int) kd("bucket_of_greed.max-charges", 2);
            default -> (int) kd("jumbo_rocket.max-charges", 3);
        };
    }

    private int rechargeSeconds(String id) {
        return switch (id) {
            case "bucket_of_malk" -> (int) kd("bucket_of_malk.recharge-seconds", 60);
            case "bucket_of_greed" -> (int) kd("bucket_of_greed.recharge-seconds", 60);
            default -> (int) kd("jumbo_rocket.recharge-seconds", 30);
        };
    }

    private static boolean isChargeItem(String id) {
        return id.equals("bucket_of_malk") || id.equals("bucket_of_greed") || id.equals("jumbo_rocket");
    }

    /** Called by the registry after it built a Kings item: charge items get their charges and lore. */
    public void decorate(ItemStack item, Weapon w) {
        if (!isChargeItem(w.id)) return;
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(chargesKey, PersistentDataType.INTEGER, maxCharges(w.id));
        pdc.set(nextKey, PersistentDataType.LONG, 0L);
        meta.lore(chargeLore(w, maxCharges(w.id)));
        item.setItemMeta(meta);
    }

    private List<Component> chargeLore(Weapon w, int charges) {
        List<Component> lore = new ArrayList<>();
        lore.add(line(w.tagline, NamedTextColor.WHITE));
        if (w.id.equals("jumbo_rocket")) lore.add(line("Flight Duration: " + (int) kd("jumbo_rocket.flight-power", 3), NamedTextColor.GRAY));
        lore.add(Component.empty());
        lore.add(line("Charges: ", NamedTextColor.GRAY).append(line(charges + "/" + maxCharges(w.id), NamedTextColor.YELLOW)));
        lore.add(line("Recharges 1 every " + rechargeSeconds(w.id) + "s", NamedTextColor.DARK_GRAY));
        if (w.id.equals("jumbo_rocket")) lore.add(line("Only works while flying with an elytra", NamedTextColor.DARK_GRAY));
        return lore;
    }

    private int charges(ItemStack item) {
        Integer c = item.getItemMeta().getPersistentDataContainer().get(chargesKey, PersistentDataType.INTEGER);
        return c == null ? 0 : c;
    }

    private void setCharges(ItemStack item, Weapon w, int value, long next) {
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(chargesKey, PersistentDataType.INTEGER, value);
        pdc.set(nextKey, PersistentDataType.LONG, next);
        meta.lore(chargeLore(w, value));
        item.setItemMeta(meta);
    }

    private void rechargeInventory(Player p, long now) {
        int size = p.getInventory().getSize();
        for (int slot = 0; slot < size; slot++) {
            ItemStack item = p.getInventory().getItem(slot);
            if (item == null || item.getType().isAir() || !item.hasItemMeta()) continue;
            Weapon w = reg.of(item);
            if (w == null || !isChargeItem(w.id)) continue;
            int max = maxCharges(w.id);
            int c = charges(item);
            if (c >= max) continue;
            Long next = item.getItemMeta().getPersistentDataContainer().get(nextKey, PersistentDataType.LONG);
            long due = next == null ? 0L : next;
            if (due == 0L) {
                setCharges(item, w, c, now + rechargeSeconds(w.id) * 1000L);
                p.getInventory().setItem(slot, item);
            } else if (now >= due) {
                int nc = c + 1;
                setCharges(item, w, nc, nc >= max ? 0L : now + rechargeSeconds(w.id) * 1000L);
                p.getInventory().setItem(slot, item);
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.6f, 1.6f);
            }
        }
    }

    private void useCharge(Player p, Weapon w, ItemStack item) {
        int c = charges(item);
        if (c <= 0) {
            p.sendActionBar(Component.text(w.name + " is recharging", NamedTextColor.GRAY));
            return;
        }
        if (p.getCooldown(item.getType()) > 0) return;
        switch (w.id) {
            case "bucket_of_malk" -> {
                p.setFoodLevel(Math.min(20, p.getFoodLevel() + 6));
                p.setSaturation(Math.min(p.getFoodLevel(), p.getSaturation() + 14.4f));
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_EAT, 1f, 1.0f);
                p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1.5, 0), 6, 0.3, 0.2, 0.3, 0);
            }
            case "bucket_of_greed" -> {
                p.setFoodLevel(Math.min(20, p.getFoodLevel() + 4));
                p.setSaturation(Math.min(p.getFoodLevel(), p.getSaturation() + 9.6f));
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1, false, true, true));
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 2400, 0, false, true, true));
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_EAT, 1f, 0.8f);
                p.getWorld().spawnParticle(Particle.HEART, p.getLocation().add(0, 1.8, 0), 4, 0.3, 0.2, 0.3, 0);
            }
            default -> {
                if (!p.isGliding()) {
                    p.sendActionBar(Component.text("Only works while flying with an elytra", NamedTextColor.GRAY));
                    return;
                }
                rocketBoost(p);
            }
        }
        p.setCooldown(item.getType(), w.id.equals("jumbo_rocket") ? 10 : 32);
        long now = System.currentTimeMillis();
        Long next = item.getItemMeta().getPersistentDataContainer().get(nextKey, PersistentDataType.LONG);
        long due = (next == null || next == 0L) ? now + rechargeSeconds(w.id) * 1000L : next;
        setCharges(item, w, c - 1, due);
        p.getInventory().setItemInMainHand(item);
    }

    private void rocketBoost(Player p) {
        int duration = 10 * ((int) kd("jumbo_rocket.flight-power", 3) + 1);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 1f);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || !p.isGliding() || t++ > duration) {
                    cancel();
                    return;
                }
                Vector d = p.getEyeLocation().getDirection();
                Vector v = p.getVelocity();
                p.setVelocity(v.add(new Vector(
                        d.getX() * 0.1 + (d.getX() * 1.5 - v.getX()) * 0.5,
                        d.getY() * 0.1 + (d.getY() * 1.5 - v.getY()) * 0.5,
                        d.getZ() * 0.1 + (d.getZ() * 1.5 - v.getZ()) * 0.5)));
                p.getWorld().spawnParticle(Particle.FIREWORK, p.getLocation(), 3, 0.1, 0.1, 0.1, 0.02);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    // ==================================================================
    // events
    // ==================================================================

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        ItemStack item = p.getInventory().getItemInMainHand();
        Weapon w = reg.of(item);
        if (w == null || !w.category.equals("kings") || !isChargeItem(w.id)) return;
        e.setUseItemInHand(Event.Result.DENY);   // never the vanilla bite or rocket
        useCharge(p, w, item);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        // wardens spare whoever carries the Warden Battleaxe
        if (e.getDamager() instanceof Warden && e.getEntity() instanceof Player victim && carries(victim, "wardens_battle_axe")) {
            e.setCancelled(true);
            return;
        }
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity v)) return;
        if (plugin.crazy().isSilent(p)) return;
        Weapon w = reg.of(p.getInventory().getItemInMainHand());
        if (w == null || !w.category.equals("kings")) return;
        if (v instanceof Player vp && vp != p) {
            lastHitPlayer.put(p.getUniqueId(), vp.getUniqueId());
            lastHitTime.put(p.getUniqueId(), System.currentTimeMillis());
        }
        switch (w.id) {
            case "shockwave" -> smash(p, v);
            case "void_hammer" -> v.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION,
                    (int) kd("afloat.ticks", 30), 1, false, true, true));
            case "lifestealer" -> lifeHit(p, v, e);
            default -> { }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (e.getEntity() instanceof Warden && e.getTarget() instanceof Player p && carries(p, "wardens_battle_axe")) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null) return;
        Weapon w = reg.of(killer.getInventory().getItemInMainHand());
        if (w != null && w.id.equals("wardens_battle_axe")) bloom(killer, e.getEntity().getLocation());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        stripSteals(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        for (Steal s : new ArrayList<>(steals)) {
            if (s.victim().equals(id) || s.attacker().equals(id)) endSteal(s);
        }
        stripSteals(p);
        lifestealUntil.remove(id);
        bloodUntil.remove(id);
        heartStealUntil.remove(id);
        chainUntil.remove(id);
        rooted.remove(id);
        blitzCombo.remove(id);
        blitzLast.remove(id);
        lastHitPlayer.remove(id);
        lastHitTime.remove(id);
    }
}
