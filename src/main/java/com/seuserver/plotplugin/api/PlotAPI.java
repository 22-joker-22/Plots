package com.seuserver.plotplugin.api;

import com.seuserver.plotplugin.PlotPlugin;
import com.seuserver.plotplugin.data.PlotData;
import com.seuserver.plotplugin.manager.PlotManager;
import com.seuserver.plotplugin.util.ChatUtil;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;

/**
 * API pública do PlotPlugin para integração com o plugin de rankup.
 *
 * ── Como usar no plugin de Rankup ────────────────────────────────────────
 *
 *  1. Adicione o PlotPlugin.jar no classpath (provided / compileOnly).
 *
 *  2. No evento de prestígio:
 *
 *     import com.seuserver.plotplugin.api.PlotAPI;
 *
 *     // Uma única linha:
 *     PlotAPI.onPrestige(player, novoNivelDePrestigio);
 *
 * ─────────────────────────────────────────────────────────────────────────
 */
public class PlotAPI {

    private static PlotPlugin instance;

    public static void init(PlotPlugin plugin) { instance = plugin; }

    /**
     * Chamado quando o jogador sobe de prestígio.
     * Expande o plot, dispara animação e milestone automaticamente.
     *
     * @param player      Jogador que prestígiou
     * @param newPrestige Novo nível de prestígio (1, 2, 3…)
     * @return true se expandiu, false se não tem plot ou já está no máximo
     */
    public static boolean onPrestige(Player player, int newPrestige) {
        if (instance == null) return false;
        PlotManager mgr = instance.getPlotManager();
        boolean expanded = mgr.expandPlot(player.getUniqueId(), newPrestige);
        if (expanded) {
            PlotData plot = mgr.getStorage().getPlotByOwner(player.getUniqueId());
            if (plot != null) {
                player.sendMessage(ChatUtil.prefix() + ChatUtil.msg("plot-expanded",
                        Map.of("size", String.valueOf(plot.getCurrentSize()),
                               "prestige", String.valueOf(newPrestige))));
            }
        }
        return expanded;
    }

    /** Tamanho atual do plot do jogador. -1 se não tiver plot. */
    public static int getPlotSize(UUID uuid) {
        if (instance == null) return -1;
        PlotData d = instance.getPlotManager().getStorage().getPlotByOwner(uuid);
        return d != null ? d.getCurrentSize() : -1;
    }

    /** Tamanho do plot para o nível de prestígio informado. */
    public static int getSizeForPrestige(int prestige) {
        if (instance == null) return -1;
        return instance.getPlotManager().getSizeForPrestige(prestige);
    }

    /** true se o jogador tem plot reivindicado. */
    public static boolean hasPlot(UUID uuid) {
        if (instance == null) return false;
        return instance.getPlotManager().getStorage().getPlotByOwner(uuid) != null;
    }

    /** Retorna o PlotData do jogador, ou null. */
    public static PlotData getPlot(UUID uuid) {
        if (instance == null) return null;
        return instance.getPlotManager().getStorage().getPlotByOwner(uuid);
    }

    /** Teleporta o jogador para o próprio plot. */
    public static boolean teleportHome(Player player) {
        if (instance == null) return false;
        PlotManager mgr = instance.getPlotManager();
        PlotData plot = mgr.getStorage().getPlotByOwner(player.getUniqueId());
        if (plot == null) return false;
        mgr.teleportHome(player, plot);
        return true;
    }
}
