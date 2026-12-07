package com.wepons.dialog;

import com.wepons.Wepons;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** messages.yml, MiniMessage. Missing keys fall back to the bundled file, then to the key itself. */
public final class Messages {

    private final Wepons plugin;
    private YamlConfiguration cfg;

    public Messages(Wepons plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        File f = new File(plugin.getDataFolder(), "messages.yml");
        if (!f.exists()) plugin.saveResource("messages.yml", false);
        cfg = YamlConfiguration.loadConfiguration(f);
        var in = plugin.getResource("messages.yml");
        if (in != null) cfg.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
    }

    /** Raw text of a key (the key itself when missing). */
    public String raw(String key) {
        String s = cfg.getString(key);
        return s == null ? key : s;
    }

    /** Chat component: MiniMessage with the dialog colours as tags (c_on, c_off, c_gold, ...) and unparsed placeholders. */
    public Component chat(String key, String... pairs) {
        List<TagResolver> r = new ArrayList<>();
        Ui ui = plugin.ui();
        for (String k : Ui.KEYS) r.add(TagResolver.resolver("c_" + k, Tag.styling(ui.color(k))));
        for (int i = 0; i + 1 < pairs.length; i += 2) r.add(Placeholder.unparsed(pairs[i], pairs[i + 1]));
        return MiniMessage.miniMessage().deserialize(raw(key), TagResolver.resolver(r));
    }

    public void send(CommandSender to, String key, String... pairs) {
        to.sendMessage(chat(key, pairs));
    }

    /** Plain label for dialogs (placeholders {name} replaced, no tags). */
    public String label(String key, String... pairs) {
        String s = raw(key);
        for (int i = 0; i + 1 < pairs.length; i += 2) s = s.replace("{" + pairs[i] + "}", pairs[i + 1]);
        return s;
    }

    /** Setting label: messages.yml settings.<path with dots as dashes>, else the path. */
    public String setting(String path) {
        String k = "settings." + path.replace('.', '-');
        String s = cfg.getString(k);
        return s == null ? path : s;
    }
}
