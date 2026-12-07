package com.wepons.dialog;

import com.wepons.Wepons;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Colour picker: one button per colour, the label is the sample text in that colour, a green tick marks the current one. */
public final class ColorDialog {

    private static final String[][] PALETTE = {
            {"Cream", "FFF0CC"}, {"Sand", "F7E2AD"}, {"Gold", "F1D58F"}, {"Yellow", "FADE55"},
            {"Orange", "FF9A3C"}, {"Red", "FF1717"}, {"Pink", "FF8AF0"}, {"Purple", "A855F7"},
            {"Blue", "5490FF"}, {"Sky", "91B8FF"}, {"Cyan", "2DD4BF"}, {"Green", "80ED26"},
            {"Lime", "D9F99D"}, {"White", "FFFFFF"}, {"Gray", "9CA3AF"}, {"Dark", "4B5563"}};

    private final Wepons plugin;

    public ColorDialog(Wepons plugin) {
        this.plugin = plugin;
    }

    public void open(Player p, String key) {
        Ui ui = plugin.ui();
        if (!java.util.Arrays.asList(Ui.KEYS).contains(key)) return;
        String current = ui.hex(key).substring(1);
        List<String> actions = new ArrayList<>();
        for (String[] c : PALETTE) {
            Component label = Component.empty();
            if (c[1].equalsIgnoreCase(current)) label = label.append(Component.text("✔ ", ui.color("on"), net.kyori.adventure.text.format.TextDecoration.BOLD));
            TextColor col = TextColor.fromHexString("#" + c[1]);
            label = label.append(Component.text(c[0] + " " + plugin.messages().label("dialog.color-sample"), col == null ? ui.color("text") : col));
            actions.add(ui.button(label, null, 150, ui.run("weponsconfig color " + key + " " + c[1])));
        }
        actions.add(ui.button(ui.back(), null, 150, ui.run("weponsconfig page appearance")));
        String sub = plugin.messages().label("dialog.color-sub", "name", plugin.messages().label("dialog.colors." + key), "hex", "#" + current);
        String snbt = ui.dialog(plugin.messages().label("dialog.title"), ui.header(plugin.messages().label("dialog.colors." + key), sub), List.of(), actions);
        if (!ui.show(p, snbt)) plugin.messages().send(p, "chat.no-dialog");
    }

    /** A click on a colour: validate, save config.yml, reopen the picker. */
    public void apply(Player p, String key, String hex) {
        if (!java.util.Arrays.asList(Ui.KEYS).contains(key) || !hex.matches("[0-9a-fA-F]{6}")) {
            plugin.messages().send(p, "chat.invalid-value");
            return;
        }
        plugin.getConfig().set("dialog." + key, "#" + hex.toUpperCase(Locale.ROOT));
        plugin.saveConfig();
        open(p, key);
    }
}
