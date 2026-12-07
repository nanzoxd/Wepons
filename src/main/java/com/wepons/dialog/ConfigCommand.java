package com.wepons.dialog;

import com.wepons.Wepons;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** /weponsconfig (alias /wcfg): opens the config dialog. Every click of the dialogs comes back through here and re-checks wepons.admin. */
public final class ConfigCommand implements CommandExecutor, TabCompleter {

    private final Wepons plugin;

    public ConfigCommand(Wepons plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!plugin.access().admin(sender)) return true;
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            plugin.reloadAll();
            plugin.messages().send(sender, "chat.reloaded");
            if (sender instanceof Player p) plugin.configDialog().openMain(p);
            return true;
        }
        if (!(sender instanceof Player p)) {
            plugin.messages().send(sender, "chat.players-only");
            return true;
        }
        ConfigDialog cd = plugin.configDialog();
        if (args.length == 0) {
            cd.openMain(p);
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "page" -> cd.openPage(p, args.length > 1 ? args[1] : "main");
            case "apply" -> {
                if (args.length >= 5) cd.apply(p, args[1], args[2], args[3], Arrays.copyOfRange(args, 4, args.length));
                else cd.openMain(p);
            }
            case "color" -> {
                if (args.length >= 3) plugin.colorDialog().apply(p, args[1], args[2]);
                else if (args.length == 2) plugin.colorDialog().open(p, args[1]);
                else cd.openAppearance(p);
            }
            case "perm" -> {
                try {
                    if (args.length >= 4 && (args[1].equals("save") || args[1].equals("go"))) {
                        plugin.permissionsDialog().apply(p, args[1], Integer.parseInt(args[2]), Integer.parseInt(args[3]),
                                Arrays.copyOfRange(args, 4, args.length));
                    } else {
                        plugin.permissionsDialog().open(p, 0);
                    }
                } catch (NumberFormatException ex) {
                    plugin.permissionsDialog().open(p, 0);
                }
            }
            default -> cd.openMain(p);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1 && sender.hasPermission("wepons.admin") && "reload".startsWith(args[0].toLowerCase())) out.add("reload");
        return out;
    }
}
