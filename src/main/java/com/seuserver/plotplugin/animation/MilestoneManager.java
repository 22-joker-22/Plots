package com.seuserver.plotplugin.animation;

import com.seuserver.plotplugin.PlotPlugin;
import com.seuserver.plotplugin.util.ChatUtil;
import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class MilestoneManager {

    private final PlotPlugin plugin;

    private static class Entry {
        int prestige, size;
        String message;
        Entry(int p, int s, String m) { prestige = p; size = s; message = m; }
    }

    private final List<Entry> entries = new ArrayList<>();

    public MilestoneManager(PlotPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        entries.clear();
        if (!plugin.getConfig().getBoolean("milestones.enabled", true)) return;
        List<?> list = plugin.getConfig().getList("milestones.entries");
        if (list == null) return;
        for (Object obj : list) {
            if (!(obj instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) obj;
            int    p   = (int)    m.getOrDefault("prestige", 0);
            int    s   = (int)    m.getOrDefault("size",     0);
            String msg = (String) m.getOrDefault("message",  "");
            if (s > 0 && !msg.isEmpty()) entries.add(new Entry(p, s, msg));
        }
    }

    public void check(String playerName, int newSize, int prestige) {
        if (!plugin.getConfig().getBoolean("milestones.enabled", true)) return;
        for (Entry e : entries) {
            if (e.prestige == prestige && e.size == newSize) {
                String msg = e.message
                    .replace("{player}",   playerName)
                    .replace("{size}",     String.valueOf(newSize))
                    .replace("{prestige}", String.valueOf(prestige));
                for (String line : msg.split("\n"))
                    Bukkit.broadcastMessage(ChatUtil.color(line));
                return;
            }
        }
    }
}
