package com.wepons;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Remembers who holds each weapon. Holders are saved to holders.yml, so a
 * player still shows up after logging off.
 */
public final class HolderManager {

    private final Wepons plugin;
    private final File file;
    private final Map<String, Map<UUID, String>> data = new HashMap<>();
    private final Map<UUID, Set<String>> lastCarried = new HashMap<>();
    private final Map<UUID, String> lastName = new HashMap<>();
    private boolean dirty;

    public HolderManager(Wepons plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "holders.yml");
        load();
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String id : yaml.getKeys(false)) {
            ConfigurationSection sec = yaml.getConfigurationSection(id);
            if (sec == null) continue;
            Map<UUID, String> map = new LinkedHashMap<>();
            for (String uuid : sec.getKeys(false)) {
                try {
                    map.put(UUID.fromString(uuid), sec.getString(uuid, "Unknown"));
                } catch (IllegalArgumentException ignored) {
                    // bad key, skip it
                }
            }
            data.put(id, map);
        }
    }

    /** Writes holders.yml now (shutdown). Everything else goes through {@link #flushIfDirty()}. */
    public void save() {
        dirty = false;
        try {
            plugin.getDataFolder().mkdirs();
            snapshot().save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not save holders.yml: " + ex.getMessage());
        }
    }

    /** Periodic task: the YAML is built on the main thread, the disk write happens off-thread. */
    public void flushIfDirty() {
        if (!dirty) return;
        dirty = false;
        final String text = snapshot().saveToString();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                plugin.getDataFolder().mkdirs();
                java.nio.file.Files.writeString(file.toPath(), text);
            } catch (IOException ex) {
                plugin.getLogger().warning("Could not save holders.yml: " + ex.getMessage());
            }
        });
    }

    private YamlConfiguration snapshot() {
        YamlConfiguration yaml = new YamlConfiguration();
        data.forEach((id, map) -> map.forEach((uuid, name) -> yaml.set(id + "." + uuid, name)));
        return yaml;
    }

    public void forget(UUID id) {
        lastCarried.remove(id);
    }

    /** Updates the holder lists using what this player is carrying right now. Only does work when the set changed. */
    public void scan(Player p) {
        WeaponRegistry reg = plugin.registry();
        Set<String> carried = new HashSet<>();
        for (ItemStack item : p.getInventory().getContents()) {
            Weapon w = reg.of(item);
            if (w != null) carried.add(w.id);
        }

        UUID uid = p.getUniqueId();
        String name = p.getName();
        Set<String> before = lastCarried.put(uid, carried);
        if (before != null && before.equals(carried) && name.equals(lastName.get(uid))) return;
        lastName.put(uid, name);

        boolean changed = false;
        if (before == null) {
            // first look since startup: reconcile against the saved lists
            for (Weapon w : reg.all()) changed |= apply(w.id, uid, name, carried.contains(w.id));
        } else {
            for (String id : carried) changed |= apply(id, uid, name, true);
            for (String id : before) if (!carried.contains(id)) changed |= apply(id, uid, name, false);
        }
        if (changed) dirty = true;
    }

    private boolean apply(String weaponId, UUID uid, String name, boolean holds) {
        Map<UUID, String> map = data.computeIfAbsent(weaponId, k -> new LinkedHashMap<>());
        if (holds) return !name.equals(map.put(uid, name));
        return map.remove(uid) != null;
    }

    public Map<UUID, String> holdersOf(String weaponId) {
        return new LinkedHashMap<>(data.getOrDefault(weaponId, Map.of()));
    }

    public static boolean isOnline(UUID uuid) {
        return Bukkit.getPlayer(uuid) != null;
    }
}
