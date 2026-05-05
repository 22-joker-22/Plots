package com.seuserver.plotplugin.data;

import com.seuserver.plotplugin.PlotPlugin;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Persistência dos plots em plots.yml.
 *
 * Melhorias vs versão anterior:
 *  - dirty flag: só salva quando há mudanças reais
 *  - ConcurrentHashMap: elimina ConcurrentModificationException no auto-save assíncrono
 *  - nextFreeCell cacheado: findNextFreeCell não roda espiral do zero a cada claim
 */
public class PlotStorage {

    private final PlotPlugin plugin;
    private File file;

    // ConcurrentHashMap: suporta leitura concorrente sem lock (auto-save async)
    private final Map<String, PlotData> byGrid  = new ConcurrentHashMap<>();
    private final Map<UUID, PlotData>   byOwner = new ConcurrentHashMap<>();

    // Dirty flag: evita serialização desnecessária a cada auto-save
    private volatile boolean dirty = false;

    // Cache da próxima célula livre no grid (invalidado a cada claim/delete)
    private int[] cachedNextCell = null;

    public PlotStorage(PlotPlugin plugin) { this.plugin = plugin; }

    public static String key(int x, int z) { return x + "," + z; }

    // ── Dirty flag ────────────────────────────────────────────────────────

    public void markDirty()      { dirty = true; }
    public boolean isDirty()     { return dirty; }

    /** Salva apenas se houver mudanças pendentes. */
    public void saveIfDirty() {
        if (dirty) save();
    }

    // ── Load ──────────────────────────────────────────────────────────────

    public void load() {
        file = new File(plugin.getDataFolder(), "plots.yml");
        if (!file.exists()) {
            try { plugin.getDataFolder().mkdirs(); file.createNewFile(); }
            catch (IOException e) { plugin.getLogger().log(Level.SEVERE, "Falha ao criar plots.yml", e); }
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        byGrid.clear(); byOwner.clear();

        if (!cfg.contains("plots")) return;

        for (String gridKey : cfg.getConfigurationSection("plots").getKeys(false)) {
            try {
                String p = "plots." + gridKey;
                UUID   owner     = UUID.fromString(cfg.getString(p + ".owner"));
                String ownerName = cfg.getString(p + ".ownerName", "?");
                int    gridX     = cfg.getInt(p + ".gridX");
                int    gridZ     = cfg.getInt(p + ".gridZ");
                int    size      = cfg.getInt(p + ".size");
                int    prestige  = cfg.getInt(p + ".prestige", 0);

                PlotData plot = new PlotData(owner, ownerName, gridX, gridZ, size, prestige);

                cfg.getStringList(p + ".members").forEach(s -> plot.getMembers().add(UUID.fromString(s)));
                cfg.getStringList(p + ".denied").forEach(s  -> plot.getDenied().add(UUID.fromString(s)));

                if (cfg.contains(p + ".flags"))
                    cfg.getConfigurationSection(p + ".flags").getKeys(false)
                       .forEach(f -> plot.getFlags().put(f, cfg.getString(p + ".flags." + f)));

                if (cfg.getBoolean(p + ".spawn.set", false))
                    plot.setCustomSpawn(
                        cfg.getDouble(p + ".spawn.x"), cfg.getDouble(p + ".spawn.y"),
                        cfg.getDouble(p + ".spawn.z"), (float)cfg.getDouble(p + ".spawn.yaw"),
                        (float)cfg.getDouble(p + ".spawn.pitch"));

                if (cfg.contains(p + ".warps"))
                    for (String wName : cfg.getConfigurationSection(p + ".warps").getKeys(false)) {
                        String wp = p + ".warps." + wName;
                        plot.setWarp(wName,
                            cfg.getDouble(wp + ".x"), cfg.getDouble(wp + ".y"),
                            cfg.getDouble(wp + ".z"), (float)cfg.getDouble(wp + ".yaw"),
                            (float)cfg.getDouble(wp + ".pitch"));
                    }

                byGrid.put(gridKey, plot);
                byOwner.put(owner, plot);
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "Falha ao carregar plot: " + gridKey, e);
            }
        }
        plugin.getLogger().info("Plots carregados: " + byGrid.size());
        dirty = false;
    }

    // ── Save ──────────────────────────────────────────────────────────────

    public synchronized void save() {
        if (file == null) return;
        YamlConfiguration cfg = new YamlConfiguration();

        // Snapshot para evitar modificação durante iteração (safe com ConcurrentHashMap)
        for (Map.Entry<String, PlotData> entry : byGrid.entrySet()) {
            PlotData d = entry.getValue();
            String p   = "plots." + entry.getKey();

            cfg.set(p + ".owner",     d.getOwner().toString());
            cfg.set(p + ".ownerName", d.getOwnerName());
            cfg.set(p + ".gridX",     d.getGridX());
            cfg.set(p + ".gridZ",     d.getGridZ());
            cfg.set(p + ".size",      d.getCurrentSize());
            cfg.set(p + ".prestige",  d.getPrestigeLevel());

            List<String> members = new ArrayList<>();
            d.getMembers().forEach(u -> members.add(u.toString()));
            cfg.set(p + ".members", members);

            List<String> denied = new ArrayList<>();
            d.getDenied().forEach(u -> denied.add(u.toString()));
            cfg.set(p + ".denied", denied);

            d.getFlags().forEach((k, v) -> cfg.set(p + ".flags." + k, v));

            if (d.hasCustomSpawn()) {
                double[] sp = d.getCustomSpawn();
                cfg.set(p + ".spawn.set",   true);
                cfg.set(p + ".spawn.x",     sp[0]);
                cfg.set(p + ".spawn.y",     sp[1]);
                cfg.set(p + ".spawn.z",     sp[2]);
                cfg.set(p + ".spawn.yaw",   sp[3]);
                cfg.set(p + ".spawn.pitch", sp[4]);
            }

            d.getWarps().forEach((name, coords) -> {
                String wp = p + ".warps." + name;
                cfg.set(wp + ".x",     coords[0]);
                cfg.set(wp + ".y",     coords[1]);
                cfg.set(wp + ".z",     coords[2]);
                cfg.set(wp + ".yaw",   coords[3]);
                cfg.set(wp + ".pitch", coords[4]);
            });
        }

        try { cfg.save(file); dirty = false; }
        catch (IOException e) { plugin.getLogger().log(Level.SEVERE, "Falha ao salvar plots.yml", e); }
    }

    // ── Acesso ───────────────────────────────────────────────────────────

    public PlotData getPlot(int gx, int gz)    { return byGrid.get(key(gx, gz)); }
    public PlotData getPlotByOwner(UUID uuid)  { return byOwner.get(uuid); }
    public boolean  isOccupied(int gx, int gz) { return byGrid.containsKey(key(gx, gz)); }
    public Collection<PlotData> getAllPlots()   { return Collections.unmodifiableCollection(byGrid.values()); }
    public int count()                          { return byGrid.size(); }

    public void addPlot(PlotData plot) {
        byGrid.put(key(plot.getGridX(), plot.getGridZ()), plot);
        byOwner.put(plot.getOwner(), plot);
        cachedNextCell = null; // invalida cache
        markDirty();
    }

    public void removePlot(PlotData plot) {
        byGrid.remove(key(plot.getGridX(), plot.getGridZ()));
        byOwner.remove(plot.getOwner());
        cachedNextCell = null; // invalida cache
        markDirty();
    }

    // ── Cache de próxima célula ────────────────────────────────────────────

    /** Retorna a próxima célula livre em espiral a partir de (0,0). */
    public int[] findNextFreeCell() {
        if (cachedNextCell != null && !isOccupied(cachedNextCell[0], cachedNextCell[1]))
            return cachedNextCell;

        int x = 0, z = 0, dx = 0, dz = -1;
        for (int i = 0; i < 100_000; i++) {
            if (!isOccupied(x, z)) {
                cachedNextCell = new int[]{x, z};
                return cachedNextCell;
            }
            if (x == z || (x < 0 && x == -z) || (x > 0 && x == 1 - z)) {
                int t = dx; dx = -dz; dz = t;
            }
            x += dx; z += dz;
        }
        return null;
    }
}
