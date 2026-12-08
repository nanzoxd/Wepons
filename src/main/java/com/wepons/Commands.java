package com.wepons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Commands implements CommandExecutor, TabCompleter {

    private final Wepons plugin;

    public Commands(Wepons plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("holder")) {
            if (!plugin.access().check(player, "holder")) return true;
            plugin.holders().scan(player);
            WeponsGui.open(plugin, player, WeponsGui.Type.HOLDERS);
            return true;
        }

        // /wepons pack [on|off]: say you have the resource pack installed by hand (turns on the per-weapon lore frames)
        if (args.length >= 1 && args[0].equalsIgnoreCase("pack")) {
            if (!plugin.access().check(player, "pack")) return true;
            Boolean v = args.length >= 2 ? (args[1].equalsIgnoreCase("on") ? Boolean.TRUE
                    : args[1].equalsIgnoreCase("off") ? Boolean.FALSE : null) : null;
            boolean on = plugin.packSync().toggleManual(player, v);
            player.sendMessage(on ? "Weapon lore frames ON (needs the Wepons resource pack)."
                    : "Weapon lore frames OFF (plain vanilla tooltips).");
            return true;
        }

        // /wepons enchants [name]: dialog with every enchantment and its limit
        if (args.length >= 1 && (args[0].equalsIgnoreCase("enchants") || args[0].equalsIgnoreCase("enchantments"))) {
            if (!plugin.access().admin(player)) return true;
            if (args.length == 1) plugin.enchantDialogs().list(player);
            else plugin.enchantDialogs().detail(player, args[1]);
            return true;
        }
        // /wepons setenchant <name> <level>: the Apply button of the enchantment dialog
        if (args.length >= 3 && args[0].equalsIgnoreCase("setenchant")) {
            if (!plugin.access().admin(player)) return true;
            plugin.enchantDialogs().apply(player, args[1], args[2]);
            return true;
        }

        // /wepons set kills <amount> [player]: set the kill counter of the weapon in the main hand
        if (args.length >= 1 && args[0].equalsIgnoreCase("set")) {
            if (!plugin.access().admin(player)) return true;
            setKills(player, args);
            return true;
        }

        if (!plugin.access().check(player, "menu")) return true;
        WeponsGui.open(plugin, player, WeponsGui.Type.WEAPONS);
        return true;
    }

    private void setKills(Player sender, String[] args) {
        if (args.length < 3 || !args[1].equalsIgnoreCase("kills")) {
            sender.sendMessage(Component.text("Usage: /wepon set kills <amount> [player]", NamedTextColor.GRAY));
            return;
        }
        int amount;
        try {
            amount = Integer.parseInt(args[2]);
        } catch (NumberFormatException ex) {
            sender.sendMessage(Component.text("'" + args[2] + "' is not a number.", NamedTextColor.RED));
            return;
        }
        if (amount < 0 || amount > 100000) {
            sender.sendMessage(Component.text("Kills must be between 0 and 100000.", NamedTextColor.RED));
            return;
        }
        Player target = sender;
        if (args.length >= 4) {
            target = Bukkit.getPlayerExact(args[3]);
            if (target == null) {
                sender.sendMessage(Component.text("Player '" + args[3] + "' is not online.", NamedTextColor.RED));
                return;
            }
        }
        ItemStack item = target.getInventory().getItemInMainHand();
        Weapon w = plugin.registry().of(item);
        if (w == null) {
            sender.sendMessage(Component.text((target == sender ? "Hold" : target.getName() + " must hold")
                    + " a Wepons weapon in the main hand.", NamedTextColor.RED));
            return;
        }
        plugin.registry().setKills(item, amount);
        plugin.upgrades().onKill(target, item, w, amount);   // Level II check, same as a real kill
        target.getInventory().setItemInMainHand(item);
        String extra = plugin.registry().isProgressive(w) ? "" : " (this weapon does not use kills)";
        sender.sendMessage(Component.text(w.name + " kills set to " + amount + (target == sender ? "" : " for " + target.getName()) + extra, w.color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!cmd.getName().equalsIgnoreCase("wepons")) return out;
        if (args.length == 1) {
            if (sender.hasPermission("wepons.admin") && "enchants".startsWith(args[0].toLowerCase(Locale.ROOT))) out.add("enchants");
            if ("pack".startsWith(args[0].toLowerCase(Locale.ROOT))) out.add("pack");
            if (sender.hasPermission("wepons.admin") && "set".startsWith(args[0].toLowerCase(Locale.ROOT))) out.add("set");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("set") && sender.hasPermission("wepons.admin")) {
            if ("kills".startsWith(args[1].toLowerCase(Locale.ROOT))) out.add("kills");
        } else if (args.length == 3 && args[0].equalsIgnoreCase("set") && sender.hasPermission("wepons.admin")) {
            out.addAll(List.of("0", "2", "4", "5", "10"));
        } else if (args.length == 4 && args[0].equalsIgnoreCase("set") && sender.hasPermission("wepons.admin")) {
            for (Player pl : Bukkit.getOnlinePlayers()) {
                if (pl.getName().toLowerCase(Locale.ROOT).startsWith(args[3].toLowerCase(Locale.ROOT))) out.add(pl.getName());
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("pack")) {
            out.addAll(PackSync.onOff());
        } else if (args.length == 2 && args[0].equalsIgnoreCase("enchants") && sender instanceof Player p) {
            for (Enchantment e : plugin.enchantDialogs().available(p.getInventory().getItemInMainHand())) {
                String k = e.getKey().getKey();
                if (k.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(k);
            }
        }
        return out;
    }
}
