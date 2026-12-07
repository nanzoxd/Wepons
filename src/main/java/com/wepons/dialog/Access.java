package com.wepons.dialog;

import com.wepons.Wepons;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * permissions.yml: for every Wepons command an on/off switch and a rank. Applied live, no restart.
 * Rank 0 = everyone, 1 = wepons.trusted, 2 = wepons.mod, 3 = wepons.admin. Operators always pass.
 * Everything that changes settings (/weponsconfig and the enchantment editor) always needs wepons.admin, whatever is set here.
 */
public final class Access {

    public static final List<String> COMMANDS = List.of("menu", "holder", "pack");
    private static final String[] NODES = {null, "wepons.trusted", "wepons.mod", "wepons.admin"};

    private final Wepons plugin;
    private final File file;
    private YamlConfiguration yml;

    public Access(Wepons plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "permissions.yml");
        reload();
    }

    public void reload() {
        yml = YamlConfiguration.loadConfiguration(file);
        boolean missing = false;
        for (String c : COMMANDS) {
            if (!yml.isSet("commands." + c + ".enabled")) { yml.set("commands." + c + ".enabled", true); missing = true; }
            if (!yml.isSet("commands." + c + ".rank")) { yml.set("commands." + c + ".rank", 3); missing = true; }
        }
        if (missing || !file.exists()) save();
    }

    public boolean enabled(String key) {
        Object o = yml.get("commands." + key + ".enabled");
        return o instanceof Boolean b ? b : true;
    }

    public int rank(String key) {
        Object o = yml.get("commands." + key + ".rank");
        int r = o instanceof Number n ? n.intValue() : 3;
        return Math.max(0, Math.min(3, r));
    }

    public void set(String key, boolean enabled, int rank) {
        yml.set("commands." + key + ".enabled", enabled);
        yml.set("commands." + key + ".rank", Math.max(0, Math.min(3, rank)));
    }

    public void save() {
        try {
            yml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not save permissions.yml: " + ex.getMessage());
        }
    }

    /** Settings and config surfaces: wepons.admin (or op) only, not configurable. */
    public boolean admin(CommandSender s) {
        if (s.isOp() || s.hasPermission("wepons.admin")) return true;
        plugin.messages().send(s, "chat.no-permission");
        return false;
    }

    /** True when the sender may use the command; otherwise tells them why and returns false. */
    public boolean check(CommandSender s, String key) {
        if (!enabled(key)) {
            plugin.messages().send(s, "chat.command-disabled");
            return false;
        }
        int r = rank(key);
        if (r == 0 || s.isOp() || s.hasPermission("wepons.admin") || s.hasPermission(NODES[r])) return true;
        plugin.messages().send(s, "chat.no-permission");
        return false;
    }
}
