package com.wepons.dialog;

import com.wepons.Wepons;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The one place that styles every dialog. Colours come only from config.yml (dialog.*), with these defaults when a key is
 * missing or invalid. Dialogs are vanilla dialog SNBT shown with /dialog show (Minecraft 1.21.6+); text components are
 * serialized as JSON, which is valid SNBT.
 */
public final class Ui {

    public static final String[] KEYS = {"text", "label", "gold", "on", "off", "info", "info2", "special"};
    private static final Map<String, String> DEFAULTS = Map.of(
            "text", "#FFF0CC", "label", "#F7E2AD", "gold", "#F1D58F", "on", "#80ED26",
            "off", "#FF1717", "info", "#5490FF", "info2", "#91B8FF", "special", "#FADE55");

    private final Wepons plugin;

    public Ui(Wepons plugin) {
        this.plugin = plugin;
    }

    // ---- colours ----

    public String hex(String key) {
        String v = plugin.getConfig().getString("dialog." + key);
        if (v != null && v.matches("#[0-9a-fA-F]{6}")) return v.toUpperCase(Locale.ROOT);
        return DEFAULTS.getOrDefault(key, "#FFFFFF");
    }

    public static String defaultHex(String key) {
        return DEFAULTS.getOrDefault(key, "#FFFFFF");
    }

    public TextColor color(String key) {
        TextColor c = TextColor.fromHexString(hex(key));
        return c != null ? c : NamedTextColor.WHITE;
    }

    // ---- text ----

    public Component text(String s, String colorKey) {
        return Component.text(s, color(colorKey)).decoration(TextDecoration.BOLD, false);
    }

    private Component sym(String s, String colorKey) {
        return Component.text(s, color(colorKey)).decoration(TextDecoration.BOLD, true);
    }

    /** ✔ label (on) or ✖ label (off). */
    public Component onOff(boolean on, String label) {
        return (on ? sym("✔ ", "on") : sym("✖ ", "off")).append(text(label, "text"));
    }

    /** ⇄ label: value */
    public Component cycle(String label, String value) {
        return sym("⇄ ", "gold").append(text(label + ": ", "text")).append(text(value, "gold"));
    }

    public Component save() { return sym("✔ ", "on").append(text(plugin.messages().label("dialog.buttons.save"), "text")); }
    public Component close() { return sym("✖ ", "off").append(text(plugin.messages().label("dialog.buttons.close"), "text")); }
    public Component reload() { return sym("⟳ ", "info2").append(text(plugin.messages().label("dialog.buttons.reload"), "text")); }
    public Component back() { return Component.text("← " + plugin.messages().label("dialog.buttons.back"), color("off"), TextDecoration.BOLD); }
    public Component previous() { return Component.text("← " + plugin.messages().label("dialog.buttons.previous"), color("off"), TextDecoration.BOLD); }
    public Component next() { return Component.text(plugin.messages().label("dialog.buttons.next") + " →", color("off"), TextDecoration.BOLD); }
    public Component check(String label) { return sym("☑ ", "special").append(text(label, "text")); }
    public Component category(String label) { return text(label, "text"); }

    // ---- SNBT pieces ----

    public static String json(Component c) {
        return GsonComponentSerializer.gson().serialize(c);
    }

    public static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public String plain(Component c) {
        return "{type:\"minecraft:plain_message\",contents:" + json(c) + "}";
    }

    /** Header: page name, sub line in the label colour, thin divider. */
    public List<String> header(String page, String sub) {
        List<String> out = new ArrayList<>();
        out.add(plain(text(page, "text")));
        if (sub != null && !sub.isEmpty()) out.add(plain(text(sub, "label")));
        out.add(plain(text("──────────────────────", "label")));
        return out;
    }

    public String run(String command) {
        return "{type:\"minecraft:run_command\",command:\"" + esc(command) + "\"}";
    }

    public String dynamic(String template) {
        return "{type:\"minecraft:dynamic/run_command\",template:\"" + esc(template) + "\"}";
    }

    public String button(Component label, Component tooltip, int width, String action) {
        return "{label:" + json(label) + (tooltip != null ? ",tooltip:" + json(tooltip) : "") + ",width:" + width + ",action:" + action + "}";
    }

    public String slider(String key, String label, double min, double max, double step, double initial) {
        return "{type:\"minecraft:number_range\",key:\"" + key + "\",label:" + json(text(label, "label")) + ",start:" + f(min) + ",end:" + f(max)
                + ",initial:" + f(initial) + ",step:" + f(step) + ",width:300}";
    }

    public String checkbox(String key, Component label, boolean initial) {
        return "{type:\"minecraft:boolean\",key:\"" + key + "\",label:" + json(label) + ",initial:" + initial
                + ",on_true:\"true\",on_false:\"false\"}";
    }

    /** Multi-action dialog: two columns, ✖ Close centered at the bottom. */
    public String dialog(String title, List<String> body, List<String> inputs, List<String> actions) {
        return "{type:\"minecraft:multi_action\",title:" + json(text(title, "gold")) + ",can_close_with_escape:true,columns:2,"
                + "body:[" + String.join(",", body) + "],"
                + (inputs.isEmpty() ? "" : "inputs:[" + String.join(",", inputs) + "],")
                + "actions:[" + String.join(",", actions) + "],"
                + "exit_action:{label:" + json(close()) + ",width:200}}";
    }

    /** Shows the dialog; false when the server has no /dialog command. */
    public boolean show(Player p, String snbt) {
        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "dialog show " + p.getName() + " " + snbt);
    }

    public static String f(double v) {
        String s = String.format(Locale.ROOT, "%.3f", v);
        s = s.indexOf('.') >= 0 ? s.replaceAll("0+$", "").replaceAll("\\.$", ".0") : s;
        return s + "f";
    }
}
