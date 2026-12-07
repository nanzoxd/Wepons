package com.wepons.dialog;

import com.wepons.Wepons;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Command permissions: six commands per page, each with a ☑ toggle and a rank slider. Save writes permissions.yml, live. */
public final class PermissionsDialog {

    private static final int PER_PAGE = 6;
    private final Wepons plugin;

    public PermissionsDialog(Wepons plugin) {
        this.plugin = plugin;
    }

    private int pages() {
        return Math.max(1, (Access.COMMANDS.size() + PER_PAGE - 1) / PER_PAGE);
    }

    public void open(Player p, int page) {
        Ui ui = plugin.ui();
        Access acc = plugin.access();
        page = Math.max(0, Math.min(pages() - 1, page));
        int from = page * PER_PAGE, to = Math.min(Access.COMMANDS.size(), from + PER_PAGE);

        List<String> inputs = new ArrayList<>();
        StringBuilder macros = new StringBuilder();
        for (int i = from; i < to; i++) {
            String c = Access.COMMANDS.get(i);
            String name = plugin.messages().label("dialog.commands." + c);
            int local = i - from;
            inputs.add(ui.checkbox("e" + local, ui.check(name), acc.enabled(c)));
            inputs.add(ui.slider("r" + local, plugin.messages().label("dialog.rank-label", "name", name), 0, 3, 1, acc.rank(c)));
            macros.append(" $(e").append(local).append(") $(r").append(local).append(')');
        }
        List<String> body = ui.header(plugin.messages().label("dialog.pages.permissions.name"),
                plugin.messages().label("dialog.pages.permissions.sub", "page", String.valueOf(page + 1), "pages", String.valueOf(pages())));
        body.add(ui.plain(ui.text(plugin.messages().label("dialog.rank-legend"), "label")));

        List<String> actions = new ArrayList<>();
        if (page > 0) actions.add(ui.button(ui.previous(), null, 150, ui.dynamic("weponsconfig perm go " + (page - 1) + " " + page + macros)));
        if (page < pages() - 1) actions.add(ui.button(ui.next(), null, 150, ui.dynamic("weponsconfig perm go " + (page + 1) + " " + page + macros)));
        actions.add(ui.button(ui.save(), null, 150, ui.dynamic("weponsconfig perm save " + page + " " + page + macros)));
        actions.add(ui.button(ui.back(), null, 150, ui.run("weponsconfig")));
        if (!ui.show(p, ui.dialog(plugin.messages().label("dialog.title"), body, inputs, actions))) plugin.messages().send(p, "chat.no-dialog");
    }

    /** perm save|go <target> <current page> then (enabled rank) pairs for the commands of the current page. */
    public void apply(Player p, String action, int target, int cur, String[] pairs) {
        Access acc = plugin.access();
        int from = cur * PER_PAGE;
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            int idx = from + i / 2;
            if (idx >= Access.COMMANDS.size()) break;
            String c = Access.COMMANDS.get(idx);
            boolean en = pairs[i].equalsIgnoreCase("true");
            int rank;
            try {
                rank = (int) Math.round(Double.parseDouble(pairs[i + 1].replaceAll("[fFdD]$", "")));
            } catch (NumberFormatException ex) {
                rank = acc.rank(c);
            }
            acc.set(c, en, rank);
        }
        acc.save();
        if (action.equals("save")) plugin.messages().send(p, "chat.permissions-saved");
        open(p, target);
    }
}
