package com.seuserver.plotplugin.util;

import com.seuserver.plotplugin.PlotPlugin;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;

import java.util.Map;

public class ChatUtil {

    private static PlotPlugin plugin;

    public static void init(PlotPlugin pl) { plugin = pl; }

    public static String color(String msg) {
        return ChatColor.translateAlternateColorCodes('&', msg);
    }

    public static String msg(String key) {
        if (plugin == null) return key;
        String raw = plugin.getConfig().getString("messages." + key, "&c[msg." + key + " ausente]");
        return color(raw);
    }

    public static String msg(String key, Map<String, String> ph) {
        String m = msg(key);
        if (ph != null) {
            for (Map.Entry<String, String> e : ph.entrySet()) {
                m = m.replace("{" + e.getKey() + "}", e.getValue());
            }
        }
        return m;
    }

    public static void send(CommandSender s, String key) {
        s.sendMessage(prefix() + msg(key));
    }

    public static void send(CommandSender s, String key, Map<String, String> ph) {
        if (ph == null || ph.isEmpty()) { send(s, key); return; }
        s.sendMessage(prefix() + msg(key, ph));
    }

    public static void sendRaw(CommandSender s, String msg) {
        s.sendMessage(color(msg));
    }

    public static String prefix() {
        if (plugin == null) return color("&8[&6Plot&8] &r");
        return color(plugin.getConfig().getString("messages.prefix", "&8[&6Plot&8] &r"));
    }
}