package com.wepons;

import com.wepons.Weapon.Trigger;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerItemMendEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Shows every weapon's ability cooldown as its durability bar (same idea as the Bucket of Greed).
 *
 * The bar fills as the cooldown runs down and disappears when the ability is ready. A weapon that is sneaked with
 * shows the Shift + F ability, otherwise the F ability. Real durability loss is blocked, so the bar is only ever a
 * cooldown. Every weapon in the inventory is updated (not just the held one), items from older versions are fixed
 * on the fly, and an item is only rewritten when its bar actually changes (13 pixels, so at most 13 changes per cooldown).
 */
public final class CooldownBar implements Listener {

    private static final int STEPS = 26;   // twice the bar width: smooth enough, few inventory updates

    private final Wepons plugin;
    // one boss bar per player (like TuffYT Weapons): shows the ability on cooldown, a green READY flash, a red NOT READY flash
    private static final class State {
        BossBar bar;
        long until;          // end (ms) of the READY / NOT READY flash
        boolean ready;       // which flash
        Weapon weapon;
        int slot;            // 0 = Ability 1 (F), 1 = Ability 2 (Shift + F)
    }

    private final Map<UUID, State> states = new HashMap<>();

    public CooldownBar(Wepons plugin) {
        this.plugin = plugin;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
    }

    /** cooldown-display.mode: durability (item bar), bossbar, both. */
    private String mode() {
        String m = plugin.getConfig().getString("cooldown-display.mode", "durability");
        // accepts durability / bossbar / both and BOSS_BAR, DURABILITY, BOTH in any case
        return m == null ? "durability" : m.toLowerCase(java.util.Locale.ROOT).replace("_", "").replace("-", "");
    }

    private void tick() {
        WeaponRegistry reg = plugin.registry();
        Abilities abilities = plugin.abilities();
        abilities.tickReady();   // "ability ready" chat + sound
        String mode = mode();
        boolean durability = mode.equals("durability") || mode.equals("both");
        boolean bossbar = mode.equals("bossbar") || mode.equals("both");
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (bossbar) updateBossBars(p, reg, abilities); else hideBars(p);
            PlayerInventory inv = p.getInventory();
            boolean sneak = p.isSneaking();
            int size = inv.getSize();   // storage + armor + offhand
            for (int slot = 0; slot < size; slot++) {
                ItemStack item = inv.getItem(slot);
                if (item == null || item.getType().isAir()) continue;
                Weapon w = reg.of(item);
                if (w == null) continue;

                double frac = durability ? abilities.cooldownFraction(p, w, sneak) : 0;   // bossbar-only: the item bar stays empty
                int steps = frac <= 0 ? 0 : Math.max(1, (int) Math.ceil(frac * STEPS));
                int damage = steps * (WeaponRegistry.BAR_MAX / STEPS);

                ItemMeta meta = item.getItemMeta();
                if (!(meta instanceof Damageable d)) continue;
                boolean fix = meta.isUnbreakable() || !d.hasMaxDamage() || d.getMaxDamage() != WeaponRegistry.BAR_MAX;
                if (!fix && d.getDamage() == damage) continue;

                if (fix) WeaponRegistry.prepareBar(item, meta);
                d.setDamage(damage);
                item.setItemMeta(meta);
                inv.setItem(slot, item);
            }
        }
    }

    // ---------------- boss bar display ----------------

    private String cfg(String path, String def) {
        return plugin.getConfig().getString("cooldown-display.boss-bar." + path, def);
    }

    /** True when the boss bar is the (or one of the) cooldown displays. */
    public boolean usesBossBar() {
        String m = mode();
        return m.equals("bossbar") || m.equals("both");
    }

    private State state(Player p) {
        return states.computeIfAbsent(p.getUniqueId(), k -> new State());
    }

    /** An ability just became ready: green READY title for a moment. */
    public void showReady(Player p, Weapon w, Weapon.Ability a) {
        if (!usesBossBar()) return;
        State st = state(p);
        st.ready = true;
        st.weapon = w;
        st.slot = a.trigger() == Trigger.TWO ? 1 : 0;
        st.until = System.currentTimeMillis() + plugin.getConfig().getInt("cooldown-display.boss-bar.ready-display-ticks", 24) * 50L;
    }

    /** The player pressed an ability that is still recharging: red NOT READY title for a moment. */
    public void showNotReady(Player p, Weapon w, Weapon.Ability a) {
        State st = state(p);
        st.ready = false;
        st.weapon = w;
        st.slot = a.trigger() == Trigger.TWO ? 1 : 0;
        st.until = System.currentTimeMillis() + plugin.getConfig().getInt("cooldown-display.boss-bar.not-ready-display-ticks", 14) * 50L;
    }

    private static final net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer LEGACY =
            net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.builder()
                    .character('&').hexCharacter('#').hexColors().build();

    /**
     * Fills a title template. Placeholders ({ability}, {remaining}, {key}, {other}) are replaced, {color} becomes the weapon's
     * colour, and every lowercase letter of the template and of the values turns into small caps. & colour codes are kept as is.
     * Titles are not bold unless the template says &l.
     */
    private static Component render(String template, Weapon w, Map<String, String> values) {
        return LEGACY.deserialize(renderStr(template, w, values)).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false);
    }

    private static String renderStr(String template, Weapon w, Map<String, String> values) {
        String hex = String.format("&#%06X", w.color.value());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < template.length(); i++) {
            char c = template.charAt(i);
            if (c == '&' && i + 1 < template.length()) {
                if (template.charAt(i + 1) == '#' && i + 7 < template.length() + 0 && template.length() >= i + 8) {
                    sb.append(template, i, i + 8);   // &#RRGGBB
                    i += 7;
                } else {
                    sb.append(c).append(template.charAt(++i));   // &a, &l, &8 ...
                }
            } else if (c == '{') {
                int end = template.indexOf('}', i);
                if (end > i) {
                    String name = template.substring(i + 1, end);
                    if (name.equals("color")) sb.append(hex);
                    else if (values.containsKey(name)) sb.append(values.get(name));
                    else sb.append(WeaponRegistry.sc(template.substring(i, end + 1)));
                    i = end;
                } else {
                    sb.append(c);
                }
            } else {
                sb.append(WeaponRegistry.sc(String.valueOf(c)));
            }
        }
        return sb.toString();
    }

    private static Map<String, String> vals(String ability, String key, long ms, String other) {
        Map<String, String> m = new HashMap<>();
        m.put("ability", WeaponRegistry.sc(ability.toLowerCase(java.util.Locale.ROOT)));
        m.put("key", WeaponRegistry.sc(key));
        m.put("remaining", secs(ms));
        m.put("other", other == null ? "" : other);
        return m;
    }

    private static BossBar.Color color(String name, BossBar.Color def) {
        try {
            return BossBar.Color.valueOf(name.toUpperCase(java.util.Locale.ROOT));
        } catch (Exception e) {
            return def;
        }
    }

    private static BossBar.Overlay overlay(String name) {
        return switch (name.toUpperCase(java.util.Locale.ROOT)) {
            case "SEGMENTED_6", "NOTCHED_6" -> BossBar.Overlay.NOTCHED_6;
            case "SEGMENTED_10", "NOTCHED_10" -> BossBar.Overlay.NOTCHED_10;
            case "SEGMENTED_12", "NOTCHED_12" -> BossBar.Overlay.NOTCHED_12;
            case "SEGMENTED_20", "NOTCHED_20" -> BossBar.Overlay.NOTCHED_20;
            default -> BossBar.Overlay.PROGRESS;
        };
    }

    private static String secs(long ms) {
        return String.format(java.util.Locale.ROOT, "%.1f", Math.max(0, ms) / 1000.0);
    }

    private void updateBossBars(Player p, WeaponRegistry reg, Abilities abilities) {
        Weapon held = reg.of(p.getInventory().getItemInMainHand());
        State st = states.get(p.getUniqueId());
        long now = System.currentTimeMillis();
        Abilities.CdInfo[] info = new Abilities.CdInfo[2];
        if (held != null) {
            info[0] = abilities.cooldownInfo(p, held, Trigger.ONE);
            info[1] = abilities.cooldownInfo(p, held, Trigger.TWO);
        }
        boolean flash = st != null && st.weapon == held && held != null && now < st.until;

        Component title = null;
        float progress = 1f;
        BossBar.Color col = BossBar.Color.YELLOW;

        if (flash) {
            Abilities.CdInfo i = info[st.slot];
            if (i != null) {
                String key = st.slot == 0 ? Trigger.ONE.key : Trigger.TWO.key;
                if (st.ready) {
                    col = color(cfg("ready-color", "GREEN"), BossBar.Color.GREEN);
                    title = render(cfg("ready-title", "{color}\u2713 {ability} ready &8\u2022 {color}{key}"), held,
                            vals(i.ability().name(), key, 0, null));
                } else {
                    col = color(cfg("not-ready-color", "RED"), BossBar.Color.RED);
                    progress = (float) Math.max(0.0, Math.min(1.0, 1.0 - i.fraction()));
                    title = render(cfg("not-ready-title", "{color}\u2716 {ability} &8\u2022 {color}{remaining}s left"), held,
                            vals(i.ability().name(), key, i.leftMs(), null));
                }
            }
        }

        if (title == null) {
            // normal view: the ability that is recharging (Shift+F one first while sneaking), the other one as a suffix
            int main = -1;
            boolean a0 = info[0] != null && info[0].leftMs() > 0, a1 = info[1] != null && info[1].leftMs() > 0;
            if (a0 && a1) main = p.isSneaking() ? 1 : 0;
            else if (a0) main = 0;
            else if (a1) main = 1;
            if (main >= 0) {
                Abilities.CdInfo i = info[main];
                String other = "";
                int o = 1 - main;
                if (info[o] != null && info[o].leftMs() > 0) {
                    Map<String, String> ov2 = vals("", "", info[o].leftMs(), null);
                    ov2.put("number", String.valueOf(o + 1));
                    other = renderStr(cfg("secondary-format", " &8\u2503 {color}a{number} {remaining}s"), held, ov2);
                }
                String key = main == 0 ? Trigger.ONE.key : Trigger.TWO.key;
                col = color(cfg(main == 0 ? "ability1-color" : "ability2-color", main == 0 ? "YELLOW" : "PURPLE"),
                        main == 0 ? BossBar.Color.YELLOW : BossBar.Color.PURPLE);
                progress = (float) Math.max(0.0, Math.min(1.0, 1.0 - i.fraction()));   // fills while it recharges
                title = render(cfg("title", "{color}\u2694 {ability} &8\u2022 {color}{remaining}s &8\u2022 &7{key}{other}"), held,
                        vals(i.ability().name(), key, i.leftMs(), other));
            }
        }

        if (title == null) {
            if (st != null && st.bar != null) p.hideBossBar(st.bar);
            return;
        }
        st = state(p);
        BossBar.Overlay ov = overlay(cfg("style", "SOLID"));
        if (st.bar == null) {
            st.bar = BossBar.bossBar(title, progress, col, ov);
        } else {
            st.bar.name(title);
            st.bar.progress(progress);
            st.bar.color(col);
            st.bar.overlay(ov);
        }
        p.showBossBar(st.bar);   // showing an already shown bar is harmless
    }

    private void hideBars(Player p) {
        State st = states.get(p.getUniqueId());
        if (st != null && st.bar != null) p.hideBossBar(st.bar);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        hideBars(e.getPlayer());
        states.remove(e.getPlayer().getUniqueId());
    }

    public void shutdown() {
        for (Player p : Bukkit.getOnlinePlayers()) hideBars(p);
        states.clear();
    }

    /** Weapons never wear out: the durability value belongs to the cooldown bar. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onWear(PlayerItemDamageEvent e) {
        if (plugin.registry().isWeapon(e.getItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMend(PlayerItemMendEvent e) {
        if (plugin.registry().isWeapon(e.getItem())) e.setCancelled(true);
    }
}
