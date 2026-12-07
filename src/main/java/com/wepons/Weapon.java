package com.wepons;

import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One custom weapon: look, passive effects and abilities. */
public final class Weapon {

    /**
     * How an ability starts. ONE = F, TWO = Shift + F.
     * (A weapon with only one ability fires it on F or Shift + F.)
     */
    public enum Trigger {
        PASSIVE("Passive", ""),
        HIT("On Hit", ""),
        BLOCK("On Block", ""),
        ONE("Ability 1", "F"),
        TWO("Ability 2", "Shift + F"),
        THREE("Ability 3", "Sneak + Right-click");

        public final String label;
        public final String key;

        Trigger(String label, String key) {
            this.label = label;
            this.key = key;
        }

        public boolean isPower() {
            return this == ONE || this == TWO || this == THREE;
        }
    }

    public record Ability(String key, String name, Trigger trigger, int cooldown, String desc) {}

    public record Eff(PotionEffectType type, int amp) {}

    /** An ability that stays locked until the weapon has this many player kills (config: kill-unlocks.<path>). */
    public record Unlock(String path, int def, boolean streak) {}

    /** What a weapon has to do to reach Level II. */
    public enum UpType { KILLS, HITS, ABILITY }

    /** Level II task: type, default amount (config upgrades.<id> overrides it) and a short text. */
    public record Upgrade(UpType type, int amount, String desc) {}

    public final String id;
    public final String name;
    public final TextColor color;
    public final Material material;
    public final int cmd;

    public String kind;          // SWORD, AXE, CROWN ... shown in the lore header
    public String tagline = "";  // the white line under the header
    public Particle aura = Particle.CLOUD;
    public boolean worn;        // lives in the helmet slot
    public boolean swordStats;  // netherite-sword damage and attack speed
    public final List<Ability> abilities = new ArrayList<>();
    public final List<Eff> held = new ArrayList<>();   // effects while in main hand
    public final List<Eff> carry = new ArrayList<>();  // effects while anywhere in inventory
    public final Map<Enchantment, Integer> enchants = new LinkedHashMap<>();
    public final Map<String, Unlock> unlocks = new LinkedHashMap<>();  // ability key -> kills needed
    public Upgrade upgrade;  // null = this weapon has no Level II
    public String category = "relique"; // menu tab: "relique" (Relique Weapons) or "crazy" (Crazy Mythicals). The "kings" tab is filled by the KingsSMP plugin
    public double atkDamage = Double.NaN;   // custom attack damage modifier (NaN = vanilla default)
    public double atkSpeed = Double.NaN;    // custom attack speed modifier
    public boolean rightClick;              // Kings weapons: right-click also fires Ability 1 (sneak + right-click fires Ability 3)
    public double reach;                    // extra block/entity reach (The Judge: +0.5 = 3.5 blocks)

    public Weapon(String id, Material material, String name, String hex, int cmd) {
        this.id = id;
        this.material = material;
        this.name = name;
        this.color = TextColor.fromHexString(hex);
        this.cmd = cmd;
        String m = material.name();
        this.kind = m.substring(m.lastIndexOf('_') + 1);
    }

    /** Crazy Mythicals weapon: own menu tab. Its abilities are registered like any other weapon's. */
    public Weapon crazy() {
        this.category = "crazy";
        return this;
    }

    /** Kings SMP weapon: own menu tab, right-click fires Ability 1 (Sneak + right-click fires Ability 3). */
    public Weapon kings() {
        this.category = "kings";
        return this;
    }

    /** Right-click also fires Ability 1 (Sneak + right-click fires Ability 3). */
    public Weapon rightClick() {
        this.rightClick = true;
        return this;
    }

    /** Ability 3 (Sneak + right-click). */
    public Weapon three(String key, String name, int cooldown, String desc) {
        abilities.add(new Ability(key, name, Trigger.THREE, cooldown, desc));
        return this;
    }

    /** Explicit attack damage / speed attribute modifiers (replaces the vanilla defaults of the base item). */
    public Weapon stats(double damageModifier, double speedModifier) {
        this.atkDamage = damageModifier;
        this.atkSpeed = speedModifier;
        return this;
    }

    public Weapon reach(double extra) {
        this.reach = extra;
        return this;
    }

    public Weapon kind(String kind) {
        this.kind = kind;
        return this;
    }

    public Weapon tag(String tagline) {
        this.tagline = tagline;
        return this;
    }

    public Weapon aura(Particle particle) {
        this.aura = particle;
        return this;
    }

    public Weapon worn() {
        this.worn = true;
        return this;
    }

    public Weapon swordStats() {
        this.swordStats = true;
        return this;
    }

    public Weapon enchant(Enchantment e, int level) {
        enchants.put(e, level);
        return this;
    }

    /** Passive line in the lore. Effects are applied while the weapon is held. */
    public Weapon passive(String desc, Eff... effects) {
        abilities.add(new Ability("passive", "Passive", Trigger.PASSIVE, 0, desc));
        held.addAll(List.of(effects));
        return this;
    }

    /** Passive line in the lore. Effects are applied while the weapon is anywhere in the inventory. */
    public Weapon carry(String desc, Eff... effects) {
        abilities.add(new Ability("carry", "Carry", Trigger.PASSIVE, 0, desc));
        carry.addAll(List.of(effects));
        return this;
    }

    /** Passive that triggers on hit (or on block). Shown under Passives. */
    public Weapon proc(String key, String name, Trigger trigger, int cooldown, String desc) {
        abilities.add(new Ability(key, name, trigger, cooldown, desc));
        return this;
    }

    /** Ability 1 (F). */
    public Weapon one(String key, String name, int cooldown, String desc) {
        abilities.add(new Ability(key, name, Trigger.ONE, cooldown, desc));
        return this;
    }

    /** Adds a Level II task to this weapon. */
    public Weapon upgrade(UpType type, int amount, String desc) {
        this.upgrade = new Upgrade(type, amount, desc);
        return this;
    }

    /** Locks the ability with this key until the weapon has enough kills. */
    public Weapon unlock(String abilityKey, String configPath, int defaultKills) {
        unlocks.put(abilityKey, new Unlock(configPath, defaultKills, false));
        return this;
    }

    /** Like unlock(), but the kills must be in a row: dying before it is unlocked resets the count. */
    public Weapon unlockStreak(String abilityKey, String configPath, int defaultKills) {
        unlocks.put(abilityKey, new Unlock(configPath, defaultKills, true));
        return this;
    }

    /** Ability 2 (Shift + F). */
    public Weapon two(String key, String name, int cooldown, String desc) {
        abilities.add(new Ability(key, name, Trigger.TWO, cooldown, desc));
        return this;
    }
}
