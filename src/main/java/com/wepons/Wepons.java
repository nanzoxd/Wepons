package com.wepons;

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
    private ApexFx apexFx;
    private com.wepons.dialog.Ui ui;
    private com.wepons.dialog.Messages messages;
    private com.wepons.dialog.Access access;
    private com.wepons.dialog.ConfigDialog configDialog;
    private com.wepons.dialog.PermissionsDialog permissionsDialog;
    private com.wepons.dialog.ColorDialog colorDialog;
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
        apexFx = new ApexFx(this);
        ui = new com.wepons.dialog.Ui(this);
        messages = new com.wepons.dialog.Messages(this);
        access = new com.wepons.dialog.Access(this);
        configDialog = new com.wepons.dialog.ConfigDialog(this);
        permissionsDialog = new com.wepons.dialog.PermissionsDialog(this);
        colorDialog = new com.wepons.dialog.ColorDialog(this);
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

        org.bukkit.command.PluginCommand cfgCmd = getCommand("weponsconfig");
        if (cfgCmd != null) {
            com.wepons.dialog.ConfigCommand cc = new com.wepons.dialog.ConfigCommand(this);
            cfgCmd.setExecutor(cc);
            cfgCmd.setTabCompleter(cc);
        }

        getLogger().info("Loaded " + registry.all().size() + " weapons.");
    }

    @Override
    public void onDisable() {
        if (cooldownBar != null) cooldownBar.shutdown();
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

    public com.wepons.dialog.Ui ui() { return ui; }
    public com.wepons.dialog.Messages messages() { return messages; }
    public com.wepons.dialog.Access access() { return access; }
    public com.wepons.dialog.ConfigDialog configDialog() { return configDialog; }
    public com.wepons.dialog.PermissionsDialog permissionsDialog() { return permissionsDialog; }
    public com.wepons.dialog.ColorDialog colorDialog() { return colorDialog; }

    /** /weponsconfig reload: config.yml, messages.yml and permissions.yml again. */
    public void reloadAll() {
        reloadConfig();
        messages.reload();
        access.reload();
    }

    public CooldownBar cooldownBar() {
        return cooldownBar;
    }

    public ApexFx apexFx() {
        return apexFx;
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
