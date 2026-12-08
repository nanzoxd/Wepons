package com.wepons.dialog;

import com.wepons.Wepons;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Main page, the settings pages and the appearance page. Clicks run /weponsconfig sub-commands (main thread, permission re-checked). */
public final class ConfigDialog {

    record Slider(String path, double min, double max, double step, double def) {}
    record Switch(String path, boolean def) {}
    record Cycle(String path, List<String> options, String def) {}
    record Page(String id, List<Slider> sliders, List<Switch> switches, List<Cycle> cycles) {}

    public static final Map<String, Page> PAGES = new LinkedHashMap<>();

    private static void page(String id, List<Slider> s, List<Switch> w, List<Cycle> c) {
        PAGES.put(id, new Page(id, s, w, c));
    }

    static {
        page("general",
                List.of(new Slider("visuals.sweep-density", 0, 1, 0.05, 0.7), new Slider("visuals.ability-density", 0.2, 2, 0.1, 1.0)),
                List.of(new Switch("glow-when-held", true), new Switch("ban-hammer-enabled", true),
                        new Switch("visuals.model-animations", true), new Switch("visuals.apex-animations", true), new Switch("visuals.crit-signature", true),
                        new Switch("ancient-blade.progression", true), new Switch("kings-smp.restyle-lore", false)),
                List.of(new Cycle("tooltip-styles.mode", List.of("always", "pack", "off"), "always")));
        page("overhead",
                List.of(new Slider("overhead.height", 0, 2, 0.05, 0.85), new Slider("overhead.scale", 0.3, 2, 0.1, 0.9),
                        new Slider("overhead.view-range", 0.2, 2, 0.1, 0.8)),
                List.of(new Switch("overhead.enabled", false), new Switch("overhead.bob", true),
                        new Switch("overhead.hide-from-self", true), new Switch("overhead.hide-when-sneaking", false)),
                List.of(new Cycle("overhead.mode", List.of("hand", "inventory", "off"), "hand")));
        page("kings",
                List.of(new Slider("kings.cooldown-1", 5, 120, 5, 20), new Slider("kings.cooldown-2", 5, 120, 5, 35),
                        new Slider("kings.cooldown-3", 5, 120, 5, 50), new Slider("kings.surge.radius", 2, 10, 1, 5),
                        new Slider("kings.surge.freeze-ticks", 10, 100, 5, 40),
                        new Slider("kings.shockwave.chain-jumps", 1, 8, 1, 4),
                        new Slider("kings.lifesteal.seconds", 2, 20, 1, 8), new Slider("kings.venom.chance", 0, 1, 0.05, 0.3),
                        new Slider("kings.sculkbloom.seconds", 10, 300, 10, 60)),
                List.of(), List.of());
        page("damage",
                List.of(new Slider("damage.multiplier", 0.1, 3, 0.1, 1.0), new Slider("damage.player-multiplier", 0.1, 3, 0.1, 1.0),
                        new Slider("kings.detonate.damage", 1, 20, 1, 6), new Slider("kings.shockwave.chain-damage", 1, 20, 1, 6),
                        new Slider("kings.groundpound.damage", 1, 20, 1, 7), new Slider("kings.spitfire.damage", 1, 20, 1, 6),
                        new Slider("kings.shuriken.damage", 1, 20, 1, 7), new Slider("kings.swordthrow.damage", 1, 20, 1, 7),
                        new Slider("kings.spear.throw-damage", 1, 20, 1, 8), new Slider("kings.hammertoss.damage", 1, 20, 1, 4),
                        new Slider("tuning.flame-blast-damage", 1, 30, 1, 10), new Slider("tuning.slash-damage", 1, 30, 1, 10)),
                List.of(), List.of());
        page("crazy",
                List.of(new Slider("crazy.dragon.cooldown-shot", 5, 180, 5, 60), new Slider("crazy.dragon.cooldown-ride", 5, 180, 5, 60),
                        new Slider("crazy.dragon.ride-seconds", 2, 15, 1, 5), new Slider("crazy.dragon.ride-speed", 0.3, 2, 0.1, 1.0),
                        new Slider("crazy.cleaver.cooldown-swing", 5, 180, 5, 60), new Slider("crazy.cleaver.cooldown-wagon", 5, 180, 5, 30),
                        new Slider("crazy.cleaver.stun-seconds", 1, 30, 1, 20), new Slider("crazy.hourglass.cooldown-throw", 5, 180, 5, 60),
                        new Slider("crazy.hourglass.cooldown-warp", 5, 180, 5, 60), new Slider("crazy.hourglass.freeze-seconds", 1, 10, 1, 3)),
                List.of(new Switch("crazy.dragon.explosion-breaks-blocks", false)), List.of());
        page("messages", List.of(),
                List.of(new Switch("messages.ability-errors", true), new Switch("messages.save-feedback", true)), List.of());
    }

    private static final List<String> MAIN = List.of("general", "overhead", "kings", "crazy", "damage", "messages", "appearance", "permissions");

    private final Wepons plugin;

    public ConfigDialog(Wepons plugin) {
        this.plugin = plugin;
    }

    // ---- safe reads: defaults on missing or invalid values ----

    private double num(String path, double def) {
        Object o = plugin.getConfig().get(path);
        if (o instanceof Number n) return n.doubleValue();
        if (o instanceof String s) {
            try { return Double.parseDouble(s.trim()); } catch (NumberFormatException ignored) { /* default */ }
        }
        return def;
    }

    private boolean bool(String path, boolean def) {
        Object o = plugin.getConfig().get(path);
        if (o instanceof Boolean b) return b;
        if (o instanceof String s && (s.equalsIgnoreCase("true") || s.equalsIgnoreCase("false"))) return Boolean.parseBoolean(s);
        return def;
    }

    private String str(String path, List<String> options, String def) {
        Object o = plugin.getConfig().get(path);
        String s = o == null ? def : String.valueOf(o).toLowerCase(Locale.ROOT);
        return options.contains(s) ? s : def;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void write(String path, double v, double step) {
        FileConfiguration c = plugin.getConfig();
        if (step >= 1.0 && v == Math.rint(v)) c.set(path, (int) Math.rint(v));
        else c.set(path, Math.round(v * 1000.0) / 1000.0);
    }

    // ---- pages ----

    public void openMain(Player p) {
        Ui ui = plugin.ui();
        Messages m = plugin.messages();
        List<String> actions = new ArrayList<>();
        for (String id : MAIN) {
            actions.add(ui.button(ui.category(m.label("dialog.pages." + id + ".name")),
                    ui.text(m.label("dialog.pages." + id + ".sub"), "label"), 150, ui.run("weponsconfig page " + id)));
        }
        actions.add(ui.button(ui.reload(), null, 150, ui.run("weponsconfig reload")));
        String snbt = ui.dialog(m.label("dialog.title"), ui.header(m.label("dialog.main.name"), m.label("dialog.main.sub")), List.of(), actions);
        if (!ui.show(p, snbt)) fallback(p);
    }

    public void openPage(Player p, String id) {
        if (id.equals("main")) { openMain(p); return; }
        if (id.equals("appearance")) { openAppearance(p); return; }
        if (id.equals("permissions")) { plugin.permissionsDialog().open(p, 0); return; }
        Page pg = PAGES.get(id);
        if (pg == null) { openMain(p); return; }
        Ui ui = plugin.ui();
        Messages m = plugin.messages();

        List<String> inputs = new ArrayList<>();
        StringBuilder macros = new StringBuilder();
        for (int i = 0; i < pg.sliders().size(); i++) {
            Slider s = pg.sliders().get(i);
            String key = String.valueOf((char) ('a' + i));
            inputs.add(ui.slider(key, m.setting(s.path()), s.min(), s.max(), s.step(), clamp(num(s.path(), s.def()), s.min(), s.max())));
            macros.append(" $(").append(key).append(')');
        }
        boolean hasSliders = !pg.sliders().isEmpty();
        String base = "weponsconfig apply " + id + " ";

        List<String> actions = new ArrayList<>();
        for (Switch sw : pg.switches()) {
            boolean on = bool(sw.path(), sw.def());
            String cmd = base + "toggle " + sw.path();
            actions.add(ui.button(ui.onOff(on, m.setting(sw.path())), null, 150, hasSliders ? ui.dynamic(cmd + macros) : ui.run(cmd)));
        }
        for (Cycle cy : pg.cycles()) {
            String cmd = base + "cycle " + cy.path();
            actions.add(ui.button(ui.cycle(m.setting(cy.path()), str(cy.path(), cy.options(), cy.def())), null, 150,
                    hasSliders ? ui.dynamic(cmd + macros) : ui.run(cmd)));
        }
        if (hasSliders) actions.add(ui.button(ui.save(), null, 150, ui.dynamic(base + "save -" + macros)));
        actions.add(ui.button(ui.back(), null, 150, ui.run("weponsconfig")));

        String snbt = ui.dialog(m.label("dialog.title"), ui.header(m.label("dialog.pages." + id + ".name"), m.label("dialog.pages." + id + ".sub")), inputs, actions);
        if (!ui.show(p, snbt)) fallback(p);
    }

    /** apply <page> <save|toggle|cycle> <arg|-> then the slider values in order. */
    public void apply(Player p, String id, String action, String arg, String[] values) {
        Page pg = PAGES.get(id);
        if (pg == null) { openMain(p); return; }
        for (int i = 0; i < pg.sliders().size() && i < values.length; i++) {
            Slider s = pg.sliders().get(i);
            try {
                double v = Double.parseDouble(values[i].replaceAll("[fFdD]$", ""));
                v = clamp(Math.round(v / s.step()) * s.step(), s.min(), s.max());
                write(s.path(), v, s.step());
            } catch (NumberFormatException ex) {
                write(s.path(), s.def(), s.step());   // invalid value: back to the default
            }
        }
        switch (action) {
            case "toggle" -> {
                for (Switch sw : pg.switches()) {
                    if (sw.path().equals(arg)) plugin.getConfig().set(sw.path(), !bool(sw.path(), sw.def()));
                }
            }
            case "cycle" -> {
                for (Cycle cy : pg.cycles()) {
                    if (!cy.path().equals(arg)) continue;
                    int at = cy.options().indexOf(str(cy.path(), cy.options(), cy.def()));
                    plugin.getConfig().set(cy.path(), cy.options().get((at + 1) % cy.options().size()));
                }
            }
            default -> { }
        }
        plugin.saveConfig();
        if (action.equals("save")) {
            if (bool("messages.save-feedback", true)) plugin.messages().send(p, "chat.saved");
            openMain(p);
        } else {
            openPage(p, id);
        }
    }

    public void openAppearance(Player p) {
        Ui ui = plugin.ui();
        Messages m = plugin.messages();
        List<String> actions = new ArrayList<>();
        for (String k : Ui.KEYS) {
            actions.add(ui.button(ui.text(m.label("dialog.colors." + k), k),
                    ui.text(ui.hex(k), "label"), 150, ui.run("weponsconfig color " + k)));
        }
        actions.add(ui.button(ui.back(), null, 150, ui.run("weponsconfig")));
        String snbt = ui.dialog(m.label("dialog.title"), ui.header(m.label("dialog.pages.appearance.name"), m.label("dialog.pages.appearance.sub")), List.of(), actions);
        if (!ui.show(p, snbt)) fallback(p);
    }

    /** No dialog support: the settings as a short chat list. */
    public void fallback(Player p) {
        Messages m = plugin.messages();
        m.send(p, "chat.no-dialog");
        for (Page pg : PAGES.values()) {
            for (Slider s : pg.sliders()) m.send(p, "chat.fallback-line", "path", s.path(), "value", String.valueOf(num(s.path(), s.def())));
            for (Switch s : pg.switches()) m.send(p, "chat.fallback-line", "path", s.path(), "value", String.valueOf(bool(s.path(), s.def())));
            for (Cycle s : pg.cycles()) m.send(p, "chat.fallback-line", "path", s.path(), "value", str(s.path(), s.options(), s.def()));
        }
    }
}
