package com.seuserver.plotplugin.manager;

import com.seuserver.plotplugin.PlotPlugin;
import com.seuserver.plotplugin.animation.AnimationManager;
import com.seuserver.plotplugin.animation.MilestoneManager;
import com.seuserver.plotplugin.border.PlotBorderManager;
import com.seuserver.plotplugin.data.PlotData;
import com.seuserver.plotplugin.data.PlotStorage;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

public class PlotManager {

    private final PlotPlugin        plugin;
    private final PlotStorage       storage;
    private final AnimationManager  animation;
    private final MilestoneManager  milestone;
    private final PlotBorderManager borderManager;

    private static final int DEFAULT_GAP = 256;

    // Configs cacheadas — relidas só no reloadConfig()
    private int maxSlotSize;
    private int cellSize;
    private int defaultSize;
    private List<Integer> prestigeSizes;
    private World plotWorld;

    // Altura base do chão — 1.21 usa min/maxHeight dinâmicos
    public static final int FLOOR_Y = 64;

    public PlotManager(PlotPlugin plugin, PlotStorage storage,
                       AnimationManager animation, MilestoneManager milestone,
                       PlotBorderManager borderManager) {
        this.plugin        = plugin;
        this.storage       = storage;
        this.animation     = animation;
        this.milestone     = milestone;
        this.borderManager = borderManager;
    }

    // ── Init ─────────────────────────────────────────────────────────────

    public void init() {
        reloadConfig();
        plotWorld = getOrCreateWorld();
    }

    public void reloadConfig() {
        maxSlotSize   = plugin.getConfig().getInt("max-slot-size", 512);
        int gap       = plugin.getConfig().getInt("cell-gap", DEFAULT_GAP);
        cellSize      = maxSlotSize + gap;
        prestigeSizes = plugin.getConfig().getIntegerList("prestige-sizes");
        if (prestigeSizes.isEmpty()) prestigeSizes.add(1);
        defaultSize   = prestigeSizes.get(0);
    }

    private World getOrCreateWorld() {
        String name = plugin.getConfig().getString("plot-world", "plotworld");
        World w = Bukkit.getWorld(name);
        if (w != null) return w;

        WorldCreator creator = new WorldCreator(name)
                .generator(new com.seuserver.plotplugin.generator.VoidGenerator())
                .type(WorldType.FLAT)
                .generateStructures(false);
        w = creator.createWorld();
        if (w != null) {
            w.setSpawnFlags(false, false);
            w.setGameRule(GameRule.DO_MOB_SPAWNING,   false);
            w.setGameRule(GameRule.DO_WEATHER_CYCLE,  false);
            w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
            w.setGameRule(GameRule.DO_FIRE_TICK,      false);
            w.setGameRule(GameRule.MOB_GRIEFING,      false);
            w.setTime(6000);
            // Border global gigante sem dano — usamos per-player
            w.getWorldBorder().setSize(60_000_000);
            w.getWorldBorder().setDamageAmount(0);
            plugin.getLogger().info("Mundo de plots criado: " + name);
        }
        return w;
    }

    // ── Claim ─────────────────────────────────────────────────────────────

    public PlotData claimNextAvailable(UUID ownerUUID, String ownerName) {
        int[] cell = storage.findNextFreeCell();
        if (cell == null) return null;

        int size = getSizeForPrestige(0);
        PlotData plot = new PlotData(ownerUUID, ownerName, cell[0], cell[1], size, 0);
        storage.addPlot(plot);
        // addPlot já chama markDirty(); save explícito aqui para garantir persistência imediata
        storage.save();

        int[] org = plotOrigin(plot);
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                animation.buildInstant(plot, org[0], org[1], plotWorld);
            }
        });
        return plot;
    }

    // ── Expansão ──────────────────────────────────────────────────────────

    /**
     * Expande o plot para o tamanho do novo prestígio.
     * Retorna false se não houver plot, já estiver no max, ou o prestígio não subir.
     */
    public boolean expandPlot(UUID ownerUUID, int newPrestige) {
        PlotData plot = storage.getPlotByOwner(ownerUUID);
        if (plot == null) return false;

        int newSize = getSizeForPrestige(newPrestige);
        if (newSize <= plot.getCurrentSize()) return false;

        int oldSize = plot.getCurrentSize();

        plot.setCurrentSize(newSize);
        plot.setPrestigeLevel(newPrestige);
        storage.markDirty();
        storage.save();

        int[] org = plotOrigin(plot);

        if (plotWorld != null)
            animation.animateExpansion(plot, oldSize, org[0], org[1], plotWorld, ownerUUID);

        milestone.check(plot.getOwnerName(), newSize, newPrestige);
        return true;
    }

    // ── Resolução de posição ──────────────────────────────────────────────

    /**
     * Lookup O(1): célula do grid → confirma limites reais.
     * Retorna null se a coord for void entre plots.
     */
    public PlotData getPlotAt(Location loc) {
        if (plotWorld == null || !plotWorld.equals(loc.getWorld())) return null;

        int wx = loc.getBlockX();
        int wz = loc.getBlockZ();

        int cellX = Math.floorDiv(wx, cellSize);
        int cellZ = Math.floorDiv(wz, cellSize);

        PlotData plot = storage.getPlot(cellX, cellZ);
        if (plot == null) return null;

        int[] org = plotOrigin(plot);
        int maxX  = org[0] + plot.getCurrentSize() - 1;
        int maxZ  = org[1] + plot.getCurrentSize() - 1;

        return (wx >= org[0] && wx <= maxX && wz >= org[1] && wz <= maxZ) ? plot : null;
    }

    /** Origem (canto NW) centralizada dentro do slot. */
    public int[] plotOrigin(PlotData plot) {
        int margin = (maxSlotSize - plot.getCurrentSize()) / 2;
        return new int[]{
                plot.getGridX() * cellSize + margin,
                plot.getGridZ() * cellSize + margin
        };
    }

    // ── Operações de bloco ────────────────────────────────────────────────

    public void regeneratePlot(PlotData plot) {
        if (plotWorld == null) return;
        int[] org = plotOrigin(plot);
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                animation.buildInstant(plot, org[0], org[1], plotWorld);
            }
        });
    }

    /**
     * Limpa construções acima do chão em batches para não travar o servidor.
     * Processa uma coluna (x,z) por tick — completamente assíncrono ao cliente.
     *
     * @param onDone callback chamado quando a limpeza terminar (pode ser null)
     */
    public void clearPlot(PlotData plot, Runnable onDone) {
        if (plotWorld == null) return;
        int[] org  = plotOrigin(plot);
        int size   = plot.getCurrentSize();
        int minY   = FLOOR_Y + 1;
        int maxY   = plotWorld.getMaxHeight() - 1;

        // Coleta todas as colunas (x,z) para limpar (exclui borda)
        int inner = size - 2;
        if (inner <= 0) { if (onDone != null) onDone.run(); return; }

        // Processa em batches de 64 colunas por tick
        final int[] columnsDone = {0};
        int totalColumns        = inner * inner;
        int batchSize           = 64;

        final int[] columns = new int[totalColumns * 2];
        int idx = 0;
        for (int x = 1; x < size - 1; x++) {
            for (int z = 1; z < size - 1; z++) {
                columns[idx++] = org[0] + x;
                columns[idx++] = org[1] + z;
            }
        }

        final int finalTotalColumns = totalColumns;
        final int finalMinY         = minY;
        final int finalMaxY         = maxY;

        // Uses BukkitRunnable for self-cancellation
        new org.bukkit.scheduler.BukkitRunnable() {
            int processed_columns = 0;
            @Override
            public void run() {
                int processed = 0;
                while (processed_columns < finalTotalColumns && processed < batchSize) {
                    int ci = processed_columns * 2;
                    int wx = columns[ci];
                    int wz = columns[ci + 1];
                    for (int y = finalMinY; y <= finalMaxY; y++) {
                        Block b = plotWorld.getBlockAt(wx, y, wz);
                        if (b.getType() != Material.AIR) {
                            b.setType(Material.AIR, false);
                        }
                    }
                    processed_columns++;
                    processed++;
                }
                if (processed_columns >= finalTotalColumns) {
                    cancel();
                    if (onDone != null) onDone.run();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Sobrecarga sem callback para compatibilidade. */
    public void clearPlot(PlotData plot) { clearPlot(plot, null); }

    /** Remove completamente o chão do plot (para /p delete). */
    public void wipePlotFloor(PlotData plot) {
        if (plotWorld == null) return;
        int[] org = plotOrigin(plot);
        int size  = plot.getCurrentSize();
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                for (int x = 0; x < size; x++) {
                    for (int z = 0; z < size; z++) {
                        plotWorld.getBlockAt(org[0] + x, FLOOR_Y, org[1] + z).setType(Material.AIR, false);
                    }
                }
            }
        });
    }

    // ── Teleporte ─────────────────────────────────────────────────────────

    public void teleportHome(Player player, PlotData plot) {
        if (plotWorld == null) return;
        if (plot.hasCustomSpawn()) {
            double[] sp = plot.getCustomSpawn();
            player.teleport(new Location(plotWorld, sp[0], sp[1], sp[2], (float)sp[3], (float)sp[4]));
        } else {
            teleportCenter(player, plot);
        }
        // Aplica border 2 ticks após teleporte (garante que chunk carregou)
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                borderManager.applyBorder(player, plot, PlotManager.this);
            }
        }, 2L);
    }

    public void teleportCenter(Player player, PlotData plot) {
        if (plotWorld == null) return;
        int[] org = plotOrigin(plot);
        int cx    = org[0] + plot.getCurrentSize() / 2;
        int cz    = org[1] + plot.getCurrentSize() / 2;
        int cy    = Math.max(FLOOR_Y + 1, plotWorld.getHighestBlockYAt(cx, cz) + 1);
        player.teleport(new Location(plotWorld, cx + 0.5, cy, cz + 0.5, 0f, 0f));
    }

    public void teleportWarp(Player player, PlotData plot, String name) {
        if (plotWorld == null) return;
        double[] w = plot.getWarp(name);
        if (w == null) return;
        player.teleport(new Location(plotWorld, w[0], w[1], w[2], (float)w[3], (float)w[4]));
    }

    // ── WorldBorder ───────────────────────────────────────────────────────

    public void applyBorderIfNeeded(Player player) {
        if (plotWorld == null || !player.getWorld().equals(plotWorld)) return;
        // Usa o plot onde o jogador ESTÁ agora (pode ser o de outra pessoa)
        PlotData current = getPlotAt(player.getLocation());
        if (current != null) {
            borderManager.applyBorder(player, current, this);
        } else {
            // Está no void entre plots — remove border para não bloquear
            borderManager.removeBorder(player);
        }
    }

    public void removeBorder(Player player) {
        borderManager.removeBorder(player);
    }

    // ── Utilitários ───────────────────────────────────────────────────────

    public int getSizeForPrestige(int prestige) {
        if (prestige <= 0)                       return prestigeSizes.get(0);
        if (prestige >= prestigeSizes.size())    return prestigeSizes.get(prestigeSizes.size() - 1);
        return prestigeSizes.get(prestige);
    }

    public int getMaxPrestige()                { return prestigeSizes.size() - 1; }
    public World getPlotWorld()                { return plotWorld; }
    public PlotStorage getStorage()            { return storage; }
    public AnimationManager getAnimation()     { return animation; }
    public MilestoneManager getMilestone()     { return milestone; }
    public PlotPlugin getPlugin()              { return plugin; }
    public PlotBorderManager getBorderManager(){ return borderManager; }
}