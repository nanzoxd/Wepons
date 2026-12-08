package com.wepons;

import com.wepons.Weapon.Ability;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/**
 * Extra ability animations for the Relique weapons, in the style of ApexSMP: weapon-coloured dust that fades to a lighter shade,
 * burst, rising rings, a double helix round the player, a pillar of sparks, beams and weapon models orbiting the player.
 * Ability 2 (Shift + F) gets the big version. Particles only, plus short-lived item displays. Config: visuals.apex-animations,
 * visuals.ability-density.
 */
public final class ApexFx {

    private final Wepons plugin;

    public ApexFx(Wepons plugin) {
        this.plugin = plugin;
    }

    private double density() {
        return Math.max(0.2, Math.min(2.0, plugin.getConfig().getDouble("visuals.ability-density", 1.0)));
    }

    private int n(double base, double mult) {
        return (int) Math.max(1, Math.min(90, Math.round(base * mult * density())));
    }

    private static Color lighten(Color c) {
        return Color.fromRGB((c.getRed() + 255) / 2, (c.getGreen() + 255) / 2, (c.getBlue() + 255) / 2);
    }

    private static Particle.DustTransition fade(Color a, Color b, float size) {
        return new Particle.DustTransition(a, b, size);
    }

    /** Called after an ability of a Relique weapon ran. */
    public void play(Player p, Weapon w, Ability a, Location from) {
        if (!plugin.getConfig().getBoolean("visuals.apex-animations", true)) return;
        if (!a.trigger().isPower()) return;
        boolean big = a.trigger() == Weapon.Trigger.TWO || a.cooldown() >= 45;
        Color c1 = Color.fromRGB(w.color.value());
        Color c2 = lighten(c1);
        World world = p.getWorld();
        Location at = p.getLocation();

        // clean mode (default): one soft burst + one expanding ring + a sound. No helix, pillar, beam or orbiting models.
        boolean clean = plugin.getConfig().getBoolean("visuals.clean-effects", true);
        burst(at.clone().add(0, 1, 0), c1, c2, big ? 1.2 : 0.8);
        ring(at, big ? 4.0 : 2.5, c1, c2, big ? 16 : 12);
        if (!clean) {
            helix(p, c1, c2, big ? 34 : 22);
            if (big) pillar(at, c1, c2, 26);
            if (from != null && from.getWorld() == world && from.distanceSquared(at) > 4.0) {
                beam(from.clone().add(0, 1, 0), at.clone().add(0, 1, 0), c1, c2);
            }
        }
        if (big) {
            orbit(p, w, 44, 3);   // only when visuals.player-orbit-effects is on
            world.playSound(at, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 0.6f);
        } else {
            orbit(p, w, 22, 2);
            world.playSound(at, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.6f, 1.2f);
        }
    }

    private void burst(Location c, Color a, Color b, double mult) {
        World w = c.getWorld();
        w.spawnParticle(Particle.DUST_COLOR_TRANSITION, c, n(32, mult), 0.6, 0.7, 0.6, 0, fade(a, b, 1.4f));
        w.spawnParticle(Particle.END_ROD, c, n(5, mult), 0.3, 0.4, 0.3, 0.05);
    }

    private void ring(Location center, double radius, Color a, Color b, int ticks) {
        final Location c = center.clone().add(0, 0.15, 0);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t >= ticks) {
                    cancel();
                    return;
                }
                double r = radius * (t + 1) / ticks;
                int points = n(26, Math.max(0.6, r / 2.5));
                for (int i = 0; i < points; i++) {
                    double ang = Math.PI * 2 * i / points + t * 0.2;
                    Location pt = c.clone().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
                    c.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, pt, 1, 0, 0, 0, 0, fade(a, b, 1.2f));
                }
                t++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void helix(Player p, Color a, Color b, int ticks) {
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || t >= ticks) {
                    cancel();
                    return;
                }
                Location base = p.getLocation();
                double up = 2.3 * t / ticks;
                for (int strand = 0; strand < 2; strand++) {
                    double ang = t * 0.55 + Math.PI * strand;
                    Location pt = base.clone().add(Math.cos(ang) * 0.95, up, Math.sin(ang) * 0.95);
                    base.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, pt, n(2, 1.0), 0.03, 0.03, 0.03, 0, fade(a, b, 1.1f));
                    if (t % 3 == 0) base.getWorld().spawnParticle(Particle.END_ROD, pt, 1, 0, 0, 0, 0.01);
                }
                t++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void pillar(Location center, Color a, Color b, int ticks) {
        final Location c = center.clone();
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t >= ticks) {
                    cancel();
                    return;
                }
                World w = c.getWorld();
                for (int i = 0; i < n(6, 1.0); i++) {
                    double ang = Math.random() * Math.PI * 2, r = Math.random() * 0.6;
                    Location pt = c.clone().add(Math.cos(ang) * r, 0.1, Math.sin(ang) * r);
                    w.spawnParticle(Particle.END_ROD, pt, 0, 0, 0.35 + Math.random() * 0.25, 0, 1.0);   // direction = upwards
                }
                for (double y = 0; y < 4.5; y += 0.6) {
                    w.spawnParticle(Particle.DUST_COLOR_TRANSITION, c.clone().add(0, y + (t % 5) * 0.12, 0), 1, 0.25, 0, 0.25, 0, fade(a, b, 1.3f));
                }
                t++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void beam(Location from, Location to, Color a, Color b) {
        Vector dir = to.toVector().subtract(from.toVector());
        double len = dir.length();
        if (len < 0.1) return;
        dir.normalize();
        World w = from.getWorld();
        double step = 0.5 / density();
        for (double d = 0; d < len; d += step) {
            Location pt = from.clone().add(dir.clone().multiply(d));
            w.spawnParticle(Particle.DUST_COLOR_TRANSITION, pt, 1, 0.02, 0.02, 0.02, 0, fade(a, b, 1.2f));
            if (((int) (d / step)) % 4 == 0) w.spawnParticle(Particle.END_ROD, pt, 1, 0, 0, 0, 0.01);
        }
    }

    /** The weapon's own model orbits the player for a moment (ApexSMP rotates item displays the same way). */
    private void orbit(Player p, Weapon w, int ticks, int count) {
        if (!plugin.getConfig().getBoolean("visuals.model-animations", true)) return;
        if (!plugin.getConfig().getBoolean("visuals.player-orbit-effects", false)) return;
        ItemStack model = plugin.registry().create(w.id);
        if (model == null) return;
        final List<ItemDisplay> parts = new ArrayList<>();
        for (int i = 0; i < count; i++) parts.add(plugin.customFx().item(p.getLocation().add(0, 1.2, 0), model, 0.75f));
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || t >= ticks) {
                    for (ItemDisplay d : parts) plugin.customFx().kill(d);
                    cancel();
                    return;
                }
                double radius = 1.5 + 0.5 * Math.sin(t * 0.15);
                Location base = p.getLocation().add(0, 1.2 + 0.2 * Math.sin(t * 0.2), 0);
                for (int i = 0; i < parts.size(); i++) {
                    double ang = t * 0.28 + Math.PI * 2 * i / parts.size();
                    Location pt = base.clone().add(Math.cos(ang) * radius, 0, Math.sin(ang) * radius);
                    pt.setYaw((float) Math.toDegrees(-ang) + 90f);
                    ItemDisplay d = parts.get(i);
                    if (d.isValid()) d.teleport(pt);
                }
                t++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }
}
