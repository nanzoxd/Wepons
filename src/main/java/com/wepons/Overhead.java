package com.wepons;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Players who hold a Wepons weapon show that weapon's texture and model above their name tag:
 * one item display, no text, nothing else. The holder does not see their own. Config: "overhead:".
 */
public final class Overhead implements Listener {

    private static final String TAG = "wepons_overhead";

    private final Wepons plugin;
    private final Map<UUID, ItemDisplay> shown = new HashMap<>();
    private final Map<UUID, String> shownId = new HashMap<>();
    private BukkitTask task;
    private int tick;

    public Overhead(Wepons plugin) {
        this.plugin = plugin;
    }

    public void start() {
        for (World w : Bukkit.getWorlds()) {
            for (ItemDisplay d : w.getEntitiesByClass(ItemDisplay.class)) {
                if (d.getScoreboardTags().contains(TAG)) d.remove();   // leftovers of a crash
            }
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::run, 20L, 1L);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        for (UUID id : new ArrayList<>(shown.keySet())) remove(id);
    }

    private void remove(UUID id) {
        ItemDisplay d = shown.remove(id);
        shownId.remove(id);
        if (d != null) d.remove();
    }

    private Weapon pick(Player p, String mode) {
        Weapon w = plugin.registry().of(p.getInventory().getItemInMainHand());
        if (w != null || !mode.equals("inventory")) return w;
        for (ItemStack it : p.getInventory().getContents()) {
            Weapon x = it == null ? null : plugin.registry().of(it);
            if (x != null) return x;
        }
        return null;
    }

    private ItemStack modelStack(Player p, Weapon w) {
        ItemStack held = p.getInventory().getItemInMainHand();
        ItemStack s = plugin.registry().of(held) != null ? held.clone() : plugin.registry().create(w.id);
        s.setAmount(1);
        return s;
    }

    private void run() {
        tick++;
        if (!plugin.getConfig().getBoolean("overhead.enabled", false)) {
            for (UUID id : new ArrayList<>(shown.keySet())) remove(id);
            return;
        }
        String mode = plugin.getConfig().getString("overhead.mode", "hand").toLowerCase(java.util.Locale.ROOT);
        double height = plugin.getConfig().getDouble("overhead.height", 0.85);
        float scale = (float) plugin.getConfig().getDouble("overhead.scale", 0.9);
        boolean bob = plugin.getConfig().getBoolean("overhead.bob", true);
        boolean hideSneak = plugin.getConfig().getBoolean("overhead.hide-when-sneaking", false);
        boolean hideSelf = plugin.getConfig().getBoolean("overhead.hide-from-self", true);
        float view = (float) plugin.getConfig().getDouble("overhead.view-range", 0.8);

        for (UUID id : new ArrayList<>(shown.keySet())) {
            if (Bukkit.getPlayer(id) == null) remove(id);
        }
        if (mode.equals("off")) return;

        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            Weapon w = pick(p, mode);
            boolean ok = w != null && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR
                    && !p.hasPotionEffect(PotionEffectType.INVISIBILITY) && !(hideSneak && p.isSneaking());
            if (!ok) {
                remove(id);
                continue;
            }
            ItemDisplay d = shown.get(id);
            if (d == null || !d.isValid() || !d.getWorld().equals(p.getWorld())) {
                remove(id);
                d = spawn(p, modelStack(p, w), scale, hideSelf);
                shown.put(id, d);
                shownId.put(id, w.id);
            } else if (!w.id.equals(shownId.get(id))) {
                d.setItemStack(modelStack(p, w));
                shownId.put(id, w.id);
            }
            d.setViewRange(view);
            double h = p.getHeight() + height - (p.isSneaking() ? 0.3 : 0.0);
            if (bob) h += Math.sin((tick + (id.hashCode() & 63)) / 10.0) * 0.06;
            Location at = p.getLocation().add(0, h, 0);
            d.teleport(at);
        }
    }

    private ItemDisplay spawn(Player p, ItemStack stack, float scale, boolean hideSelf) {
        ItemDisplay d = p.getWorld().spawn(p.getLocation().add(0, 2.6, 0), ItemDisplay.class, e -> {
            e.setItemStack(stack);
            e.setBillboard(Display.Billboard.CENTER);
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GUI);
            e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale, scale, scale), new Quaternionf()));
            e.setTeleportDuration(2);
            e.setViewRange(0.8f);
            e.setPersistent(false);
            e.addScoreboardTag(TAG);
        });
        if (hideSelf) p.hideEntity(plugin, d);   // you never see your own
        return d;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        remove(e.getPlayer().getUniqueId());
    }
}
