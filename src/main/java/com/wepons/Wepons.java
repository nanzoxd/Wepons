package com.wepons;

import com.wepons.dialog.Access;
import com.wepons.dialog.ColorDialog;
import com.wepons.dialog.ConfigCommand;
import com.wepons.dialog.ConfigDialog;
import com.wepons.dialog.Messages;
import com.wepons.dialog.PermissionsDialog;
import com.wepons.dialog.Ui;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class Wepons extends JavaPlugin {

    private WeaponRegistry registry;
    private HolderManager holders;
    private Abilities abilities;
    private Relics relics;
    private VisualFX fx;
    private Upgrades upgrades;
    private EnchantDialogs enchantDialogs;
    private DisplayFX displays;
    private PackSync packSync;
    private KingsBridge kings;
    private CustomFX customFx;
    private Crazy crazy;
    private KingsSet kingsSet;
    private Overhead overhead;
    private Ui ui;
    private Messages messages;
    private Access access;
    private ConfigDialog configDialog;
    private PermissionsDialog permissionsDialog;
    private ColorDialog colorDialog;
    private CooldownBar cooldownBar;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        registry = new WeaponRegistry(this);
        kings = new KingsBridge(this);
        holders = new HolderManager(this);
        abilities = new Abilities(this);
        relics = new Relics(this);
        displays = new DisplayFX(this);
        customFx = new CustomFX(this);
        crazy = new Crazy(this);
        kingsSet = new KingsSet(this);
        overhead = new Overhead(this);
        ui = new Ui(this);
        messages = new Messages(this);
        access = new Access(this);
        configDialog = new ConfigDialog(this);
        permissionsDialog = new PermissionsDialog(this);
        colorDialog = new ColorDialog(this);
        fx = new VisualFX(this);
        upgrades = new Upgrades(this);
        enchantDialogs = new EnchantDialogs(this);

        getServer().getPluginManager().registerEvents(abilities, this);
        getServer().getPluginManager().registerEvents(crazy, this);
        getServer().getPluginManager().registerEvents(kingsSet, this);
        kingsSet.start();
        getServer().getPluginManager().registerEvents(overhead, this);
        overhead.start();
        getServer().getPluginManager().registerEvents(customFx, this);
        cooldownBar = new CooldownBar(this);
        getServer().getPluginManager().registerEvents(cooldownBar, this);
        cooldownBar.start();
        crazy.start();
        getServer().getPluginManager().registerEvents(relics, this);
        getServer().getPluginManager().registerEvents(new ProtectionListener(this), this);
        getServer().getPluginManager().registerEvents(new GuiListener(this), this);
        getServer().getPluginManager().registerEvents(new MinerListener(this), this);
        getServer().getPluginManager().registerEvents(new TreeListener(this), this);
        getServer().getPluginManager().registerEvents(fx, this);
        getServer().getPluginManager().registerEvents(upgrades, this);
        packSync = new PackSync(this);
        getServer().getPluginManager().registerEvents(packSync, this);
        packSync.start();
        abilities.start();

        Commands commands = new Commands(this);
        for (String name : new String[]{"wepons", "holder"}) {
            PluginCommand cmd = getCommand(name);
            if (cmd != null) {
                cmd.setExecutor(commands);
                cmd.setTabCompleter(commands);
            }
        }

        PluginCommand cfgCmd = getCommand("weponsconfig");
        if (cfgCmd != null) {
            ConfigCommand cc = new ConfigCommand(this);
            cfgCmd.setExecutor(cc);
            cfgCmd.setTabCompleter(cc);
        }

        // holders.yml is written in the background, at most every 30s and only when something changed
        getServer().getScheduler().runTaskTimer(this, holders::flushIfDirty, 600L, 600L);

        getLogger().info("Loaded " + registry.all().size() + " weapons.");
    }

    @Override
    public void onDisable() {
        if (abilities != null) abilities.shutdown();
        if (displays != null) displays.cleanup();
        if (crazy != null) crazy.shutdown();
        if (kingsSet != null) kingsSet.shutdown();
        if (overhead != null) overhead.shutdown();
        if (customFx != null) customFx.cleanup();
        if (holders != null) holders.save();
    }

    public WeaponRegistry registry() {
        return registry;
    }

    public Abilities abilities() {
        return abilities;
    }

    /** Ability damage after the damage options (damage.multiplier, damage.player-multiplier). Never below 0. */
    public double scaleDamage(org.bukkit.entity.LivingEntity victim, double amount) {
        double m = Math.max(0.0, getConfig().getDouble("damage.multiplier", 1.0));
        if (victim instanceof org.bukkit.entity.Player) m *= Math.max(0.0, getConfig().getDouble("damage.player-multiplier", 1.0));
        return Math.max(0.0, amount * m);
    }

    public Ui ui() { return ui; }
    public Messages messages() { return messages; }
    public Access access() { return access; }
    public ConfigDialog configDialog() { return configDialog; }
    public PermissionsDialog permissionsDialog() { return permissionsDialog; }
    public ColorDialog colorDialog() { return colorDialog; }

    /** /weponsconfig reload: config.yml, messages.yml and permissions.yml again. */
    public void reloadAll() {
        reloadConfig();
        messages.reload();
        access.reload();
    }

    public KingsSet kingsSet() {
        return kingsSet;
    }

    public Crazy crazy() {
        return crazy;
    }

    public CustomFX customFx() {
        return customFx;
    }

    public Relics relics() {
        return relics;
    }

    public VisualFX fx() {
        return fx;
    }

    public DisplayFX displays() {
        return displays;
    }

    public EnchantDialogs enchantDialogs() {
        return enchantDialogs;
    }

    public Upgrades upgrades() {
        return upgrades;
    }

    public PackSync packSync() {
        return packSync;
    }

    public KingsBridge kings() {
        return kings;
    }

    public HolderManager holders() {
        return holders;
    }
}
