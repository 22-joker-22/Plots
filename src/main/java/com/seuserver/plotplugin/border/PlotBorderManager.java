package com.seuserver.plotplugin.border;

import com.seuserver.plotplugin.PlotPlugin;
import com.seuserver.plotplugin.data.PlotData;
import com.seuserver.plotplugin.manager.PlotManager;
import org.bukkit.WorldBorder;
import org.bukkit.entity.Player;

/**
 * Gerencia a WorldBorder individual de cada jogador.
 *
 * Comportamento:
 *   - Sem dano — a border age como parede invisível, bloqueando o movimento
 *   - O jogador é empurrado de volta ao tentar passar
 *   - Cada jogador vê apenas a border centrada no PRÓPRIO plot
 *   - Ao entrar no mundo de plots a border é aplicada automaticamente
 *   - Ao sair do mundo a border é removida
 */
public class PlotBorderManager {

    private final PlotPlugin plugin;

    public PlotBorderManager(PlotPlugin plugin) {
        this.plugin = plugin;
    }

    // ── API principal ─────────────────────────────────────────────────────

    /**
     * Aplica a WorldBorder do plot ao jogador.
     * Chame após teleportar o jogador ao plot ou ao entrar no mundo.
     */
    public void applyBorder(Player player, PlotData plot, PlotManager manager) {
        double[] center = getCenter(plot, manager);
        showBorder(player, center[0], center[1], plot.getCurrentSize());
    }

    /**
     * Anima a WorldBorder crescendo suavemente de {@code fromSize} até {@code toSize}
     * ao longo de {@code durationTicks} ticks, sincronizado com a animação do chão.
     *
     * Quando border-follows-animation=false, pula direto para o tamanho final.
     */
    public void animateBorderExpansion(Player player, double fromSize, double toSize, long durationTicks) {
        WorldBorder border = player.getWorldBorder();
        if (border == null) return;

        if (!plugin.getConfig().getBoolean("animation.border-follows-animation", true)) {
            border.setSize(toSize);
            return;
        }

        // setSize(size, seconds) faz a border crescer suavemente — nativo do Bukkit
        long seconds = Math.max(1L, durationTicks / 20L);
        border.setSize(toSize, seconds);
    }

    /**
     * Remove a WorldBorder personalizada (volta ao padrão do mundo).
     * Chame ao sair do mundo de plots ou ao deletar o plot.
     */
    public void removeBorder(Player player) {
        player.setWorldBorder(null);
    }

    // ── Criação da border ─────────────────────────────────────────────────

    /**
     * Cria e exibe uma WorldBorder centrada em (centerX, centerZ) com o tamanho dado.
     * Sem dano — funciona como parede bloqueando passagem.
     */
    public void showBorder(Player player, double centerX, double centerZ, double size) {
        WorldBorder border = plugin.getServer().createWorldBorder();

        border.setCenter(centerX, centerZ);
        border.setSize(size);

        // Sem dano — a border bloqueia fisicamente sem machucar
        border.setDamageAmount(0.0);
        border.setDamageBuffer(0.0);

        // Aviso visual (borda vermelha) ao se aproximar
        border.setWarningDistance(
            plugin.getConfig().getInt("world-border.warning-distance", 2));
        border.setWarningTime(
            plugin.getConfig().getInt("world-border.warning-time", 0));

        player.setWorldBorder(border);
    }

    // ── Utilitários ───────────────────────────────────────────────────────

    /**
     * Retorna o centro (X, Z) do plot em coordenadas de mundo.
     */
    public double[] getCenter(PlotData plot, PlotManager manager) {
        int[] org  = manager.plotOrigin(plot);
        int   half = plot.getCurrentSize() / 2;
        // +0.5 para centralizar no meio do bloco
        return new double[]{ org[0] + half + 0.5, org[1] + half + 0.5 };
    }
}
