package com.seuserver.plotplugin.animation;

import com.seuserver.plotplugin.PlotPlugin;
import com.seuserver.plotplugin.border.PlotBorderManager;
import com.seuserver.plotplugin.data.PlotData;
import com.seuserver.plotplugin.manager.PlotManager;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.UUID;

/**
 * Animação de evolução do plot.
 *
 * Fases da animação:
 *  1. CHARGE    — raios de partículas sobem do chão no centro por 1.5s
 *  2. SHOCKWAVE — anel de partículas explode do centro para fora
 *  3. EXPAND    — chão cresce anel a anel com flash de luz + som por anel
 *  4. FINISH    — fogos, título na tela e som épico de conclusão
 *
 * Uma única BukkitTask timer gerencia todas as fases — sem N runTaskLater separados.
 */
public class AnimationManager {

    private final PlotPlugin        plugin;
    private final PlotBorderManager borderManager;

    // Fases (em ticks a partir do início)
    private static final int PHASE_CHARGE_TICKS    = 30;  // 1.5s de "carregamento"
    private static final int PHASE_SHOCKWAVE_TICKS = 10;  // 0.5s de shockwave
    // PHASE_EXPAND começa depois das duas acima e dura totalRings * ticksPerRing

    public AnimationManager(PlotPlugin plugin, PlotBorderManager borderManager) {
        this.plugin        = plugin;
        this.borderManager = borderManager;
    }

    // ── Geração instantânea ───────────────────────────────────────────────

    public void buildInstant(PlotData plot, int ox, int oz, World world) {
        if (world == null) return;
        Material floor  = getMat("floor-material",        Material.GRASS_BLOCK);
        Material border = getMat("border-floor-material", Material.STONE_BRICKS);
        placeSquare(world, ox, oz, plot.getCurrentSize(), floor, border);
    }

    // ── Animação principal ────────────────────────────────────────────────

    public void animateExpansion(PlotData plot, int oldSize,
                                 int ox, int oz, World world, UUID ownerUUID) {
        if (world == null) return;

        // Lê configs uma única vez — não acessa YAML a cada tick
        boolean animEnabled   = plugin.getConfig().getBoolean("animation.enabled", true);
        int     ticksPerRing  = plugin.getConfig().getInt("animation.ticks-per-ring", 2);
        Material floor        = getMat("floor-material",        Material.GRASS_BLOCK);
        Material borderFloor  = getMat("border-floor-material", Material.STONE_BRICKS);

        int newSize = plot.getCurrentSize();
        int oldRing = (oldSize - 1) / 2;
        int newRing = (newSize - 1) / 2;
        int cx      = ox + newRing;   // centro fixo no mundo
        int cz      = oz + newRing;

        if (!animEnabled) {
            replaceOldBorderWithFloor(world, cx - oldRing, cz - oldRing, oldSize, floor);
            placeSquare(world, ox, oz, newSize, floor, borderFloor);
            applyBorderFinal(ownerUUID, cx, cz, newSize);
            return;
        }

        int  totalRings  = newRing - oldRing;
        long expandTicks = (long) totalRings * ticksPerRing;
        long totalTicks  = PHASE_CHARGE_TICKS + PHASE_SHOCKWAVE_TICKS + expandTicks;

        // Border: aparece no tamanho antigo imediatamente, depois cresce
        Player owner = Bukkit.getPlayer(ownerUUID);
        if (owner != null && owner.isOnline()) {
            borderManager.showBorder(owner, cx + 0.5, cz + 0.5, Math.max(1, oldSize));
            borderManager.animateBorderExpansion(owner, oldSize, newSize, totalTicks);
        }

        // Substitui borda velha por chão logo no início
        replaceOldBorderWithFloor(world, cx - oldRing, cz - oldRing, oldSize, floor);

        // ── Máquina de estado da animação ──────────────────────────────────
        final int[]     tick       = { 0 };
        final int[]     ringIdx    = { 0 }; // quantos anéis já foram colocados
        final boolean[] shockDone  = { false };

        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            int t = tick[0]++;

            // ── FASE 1: Charge (raios subindo no centro) ──────────────────
            if (t < PHASE_CHARGE_TICKS) {
                phaseCharge(world, cx, cz, t, owner);
                return;
            }

            // ── FASE 2: Shockwave (só 1x no início do expand) ─────────────
            if (!shockDone[0]) {
                shockDone[0] = true;
                phaseShockwave(world, cx, cz, oldRing);
                // Som de "explosão" de início
                world.playSound(new Location(world, cx, PlotManager.FLOOR_Y + 1, cz),
                        Sound.ENTITY_GENERIC_EXPLODE, 0.4f, 2.0f);
                world.playSound(new Location(world, cx, PlotManager.FLOOR_Y + 1, cz),
                        Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 0.8f);
                return;
            }

            // ── FASE 3: Expand — anel a anel ──────────────────────────────
            int expandT = t - PHASE_CHARGE_TICKS - PHASE_SHOCKWAVE_TICKS;
            if (expandT < 0) return;

            int ringsToDo = expandT / ticksPerRing + 1;
            while (ringIdx[0] < ringsToDo && ringIdx[0] < totalRings) {
                int r        = oldRing + 1 + ringIdx[0];
                boolean last = (r == newRing);
                int ringSize = 2 * r + 1;
                int rox      = cx - r;
                int roz      = cz - r;

                placeRingAnimated(world, rox, roz, ringSize, floor, borderFloor, last);
                spawnRingParticles(world, rox, roz, ringSize, r, last, cx, cz);
                playRingSound(world, cx, cz, ringIdx[0], totalRings);

                if (last) {
                    phaseFinish(world, cx, cz, newSize, ownerUUID, owner);
                    task.cancel();
                    return;
                }
                ringIdx[0]++;
            }

            // Timeout de segurança
            if (expandT > expandTicks + 40) {
                placeSquare(world, ox, oz, newSize, floor, borderFloor);
                applyBorderFinal(ownerUUID, cx, cz, newSize);
                task.cancel();
            }

        }, 1L, 1L);
    }

    // ── FASE 1: Charge ────────────────────────────────────────────────────

    /**
     * Raios de partículas sobem do chão no centro — efeito de "carregando energia".
     * Fica mais intenso quanto mais perto de acabar.
     */
    private void phaseCharge(World world, int cx, int cz, int tick, Player owner) {
        double progress  = (double) tick / PHASE_CHARGE_TICKS; // 0.0 → 1.0
        int    y         = PlotManager.FLOOR_Y;
        double intensity = 1.0 + progress * 3.0; // cresce com o tempo

        // Coluna de partículas subindo
        for (int i = 0; i < (int)(intensity * 3); i++) {
            double height = (Math.random() * 4 * intensity);
            Location loc = new Location(world,
                    cx + (Math.random() - 0.5) * 2 * intensity,
                    y + height,
                    cz + (Math.random() - 0.5) * 2 * intensity);
            world.spawnParticle(Particle.END_ROD,     loc, 1, 0, 0, 0, 0);
            world.spawnParticle(Particle.TOTEM_OF_UNDYING, loc, 1, 0.1, 0.1, 0.1, 0.02);
        }

        // Espiral de partículas ao redor do centro
        double angle = tick * 0.4;
        double radius = 0.5 + progress * 2.0;
        for (int s = 0; s < 3; s++) {
            double a = angle + s * (Math.PI * 2 / 3);
            Location spiral = new Location(world,
                    cx + Math.cos(a) * radius + 0.5,
                    y + 1 + progress * 3,
                    cz + Math.sin(a) * radius + 0.5);
            world.spawnParticle(Particle.ENCHANT, spiral, 3, 0.1, 0.1, 0.1, 0.05);
        }

        // Som crescente a cada 5 ticks
        if (tick % 5 == 0) {
            float pitch = 0.5f + (float) progress * 1.5f;
            world.playSound(new Location(world, cx, y, cz),
                    Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.4f, pitch);
        }

        // Título na tela do dono (atualiza a cada 10 ticks)
        if (owner != null && owner.isOnline() && tick % 10 == 0) {
            int bars  = (int)(progress * 20);
            String bar = "§a" + "█".repeat(bars) + "§8" + "█".repeat(20 - bars);
            owner.sendTitle("§6§lEVOLUÇÃO", bar, 0, 12, 0);
        }
    }

    // ── FASE 2: Shockwave ─────────────────────────────────────────────────

    /**
     * Onda de choque expandindo do centro — marca visualmente o início da expansão.
     */
    private void phaseShockwave(World world, int cx, int cz, int oldRing) {
        int    y      = PlotManager.FLOOR_Y + 1;
        double radius = oldRing + 1;

        // Anel de partículas no raio atual do plot
        int steps = Math.max(32, (int)(radius * 8));
        for (int i = 0; i < steps; i++) {
            double angle = (2 * Math.PI / steps) * i;
            Location loc = new Location(world,
                    cx + Math.cos(angle) * radius + 0.5,
                    y,
                    cz + Math.sin(angle) * radius + 0.5);
            world.spawnParticle(Particle.FLASH,           loc, 1, 0, 0, 0, 0);
            world.spawnParticle(Particle.TOTEM_OF_UNDYING, loc, 4, 0.2, 0.5, 0.2, 0.1);
            world.spawnParticle(Particle.END_ROD,          loc, 2, 0, 0.3, 0, 0.05);
        }

        // Partículas no centro
        Location center = new Location(world, cx + 0.5, y + 1, cz + 0.5);
        world.spawnParticle(Particle.EXPLOSION,            center, 1, 0, 0, 0, 0);
        world.spawnParticle(Particle.TOTEM_OF_UNDYING,    center, 30, 1.5, 1, 1.5, 0.15);
        world.spawnParticle(Particle.ENCHANT,              center, 20, 2, 1, 2, 0.1);
    }

    // ── FASE 3: Anel de expansão ──────────────────────────────────────────

    /**
     * Coloca os blocos do anel — interior como chão, borda no último anel.
     * Anéis intermediários: só a "coroa" exterior (1 bloco de espessura) como chão.
     */
    private void placeRingAnimated(World world, int ox, int oz, int size,
                                   Material floor, Material borderFloor, boolean isLast) {
        int y = PlotManager.FLOOR_Y;
        // Coloca apenas o anel externo (interior já foi preenchido por anéis anteriores)
        for (int x = 0; x < size; x++) {
            boolean xEdge = (x == 0 || x == size - 1);
            // Linha superior e inferior
            world.getBlockAt(ox + x, y, oz).setType(
                    (isLast) ? borderFloor : floor, false);
            world.getBlockAt(ox + x, y, oz + size - 1).setType(
                    (isLast) ? borderFloor : floor, false);
            // Colunas laterais (evita cantos duplos)
            if (!xEdge) {
                world.getBlockAt(ox + x, y, oz).setType(
                        (isLast) ? borderFloor : floor, false);
            }
        }
        for (int z = 1; z < size - 1; z++) {
            world.getBlockAt(ox,          y, oz + z).setType(isLast ? borderFloor : floor, false);
            world.getBlockAt(ox + size-1, y, oz + z).setType(isLast ? borderFloor : floor, false);
        }
        // Cantos do interior do anel (blocos que não são borda do quadrado todo)
        // Apenas relevante quando size > 3 — preenche as "orelhas" da coroa
        if (size >= 5) {
            world.getBlockAt(ox+1, y, oz+1).setType(floor, false);
            world.getBlockAt(ox+size-2, y, oz+1).setType(floor, false);
            world.getBlockAt(ox+1, y, oz+size-2).setType(floor, false);
            world.getBlockAt(ox+size-2, y, oz+size-2).setType(floor, false);
        }
    }

    /**
     * Partículas no perímetro do anel recém-colocado.
     * Progressão de cor/intensidade conforme o anel cresce.
     */
    private void spawnRingParticles(World world, int ox, int oz, int size,
                                    int ringIdx, boolean isLast, int cx, int cz) {
        int    y        = PlotManager.FLOOR_Y + 1;
        double progress = Math.min(1.0, ringIdx / 10.0);

        // Partícula principal muda conforme progresso
        Particle main = isLast ? Particle.FIREWORK : Particle.TOTEM_OF_UNDYING;

        // Lado superior
        for (int x = 0; x < size; x++) {
            world.spawnParticle(main,
                    new Location(world, ox+x+0.5, y, oz+0.5),      2, 0.1, 0.3, 0.1, 0.04);
            world.spawnParticle(main,
                    new Location(world, ox+x+0.5, y, oz+size-0.5), 2, 0.1, 0.3, 0.1, 0.04);
        }
        // Lados laterais (sem cantos duplicados)
        for (int z = 1; z < size-1; z++) {
            world.spawnParticle(main,
                    new Location(world, ox+0.5,      y, oz+z+0.5), 2, 0.1, 0.3, 0.1, 0.04);
            world.spawnParticle(main,
                    new Location(world, ox+size-0.5, y, oz+z+0.5), 2, 0.1, 0.3, 0.1, 0.04);
        }

        // END_ROD subindo em cada canto para dar profundidade
        int[][] corners = {
                {ox, oz}, {ox+size-1, oz}, {ox, oz+size-1}, {ox+size-1, oz+size-1}
        };
        for (int[] corner : corners) {
            for (int h = 0; h < 3; h++) {
                world.spawnParticle(Particle.END_ROD,
                        new Location(world, corner[0]+0.5, y+h, corner[1]+0.5),
                        1, 0.05, 0.0, 0.05, 0.02);
            }
        }

        // Flash de luz no último anel
        if (isLast) {
            world.spawnParticle(Particle.FLASH,
                    new Location(world, cx+0.5, y, cz+0.5), 1, 0, 0, 0, 0);
            world.spawnParticle(Particle.ENCHANT,
                    new Location(world, cx+0.5, y+2, cz+0.5), 60, size/3.0, 1.5, size/3.0, 0.2);
        }
    }

    /**
     * Som por anel — pitch aumenta progressivamente, dando sensação de aceleração.
     */
    private void playRingSound(World world, int cx, int cz, int ringIdx, int totalRings) {
        float progress = (float) ringIdx / totalRings;
        float pitch    = 0.6f + progress * 0.8f; // 0.6 → 1.4

        Location loc = new Location(world, cx, PlotManager.FLOOR_Y + 1, cz);

        // Som principal cresce em pitch
        world.playSound(loc, Sound.BLOCK_SCULK_SENSOR_CLICKING, 0.5f, pitch);

        // A cada 3 anéis, adiciona caminho harmônico
        if (ringIdx % 3 == 0) {
            world.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.4f, pitch + 0.3f);
        }
        // Na metade, adiciona um swoosh
        if (ringIdx == totalRings / 2) {
            world.playSound(loc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.5f);
        }
    }

    // ── FASE 4: Finish ────────────────────────────────────────────────────

    private void phaseFinish(World world, int cx, int cz, int newSize,
                             UUID ownerUUID, Player owner) {
        Location center = new Location(world, cx + 0.5, PlotManager.FLOOR_Y + 1, cz + 0.5);

        // Fogos de artifício em espiral — ft[] deve ser declarado FORA do lambda
        final int[] ft = { 0 };
        plugin.getServer().getScheduler().runTaskTimer(plugin, finishTask -> {
            int tick = ft[0]++;
            if (tick > 20) { finishTask.cancel(); return; }

            double angle  = tick * 0.8;
            double radius = tick * 0.4;
            for (int layer = 0; layer < 3; layer++) {
                double a = angle + layer * (Math.PI * 2 / 3);
                Location loc = center.clone().add(
                        Math.cos(a) * radius, tick * 0.15, Math.sin(a) * radius);
                world.spawnParticle(Particle.FIREWORK,         loc, 8,  0.3, 0.3, 0.3, 0.15);
                world.spawnParticle(Particle.TOTEM_OF_UNDYING, loc, 4,  0.2, 0.2, 0.2, 0.08);
                world.spawnParticle(Particle.END_ROD,          loc, 3,  0.1, 0.2, 0.1, 0.05);
            }
        }, 1L, 1L);

        // Sons de conclusão em sequência
        world.playSound(center, Sound.ENTITY_PLAYER_LEVELUP,     1.5f, 1.0f);
        world.playSound(center, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        world.playSound(center, Sound.BLOCK_BEACON_POWER_SELECT,  1.0f, 1.2f);

        // Título e actionbar para o dono
        if (owner != null && owner.isOnline()) {
            owner.sendTitle(
                    "§6§l✦ PLOT EVOLUÍDO ✦",
                    "§e" + newSize + "x" + newSize + " §7blocos desbloqueados!",
                    10, 60, 20
            );
            owner.spigot().sendMessage(
                    net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                    net.md_5.bungee.api.chat.TextComponent.fromLegacyText(
                            "§a§l✦ §eExpansão concluída! §6" + newSize + "x" + newSize + " §a§l✦"
                    )
            );
            // Efeito de potion visual no dono
            owner.addPotionEffect(new org.bukkit.potion.PotionEffect(
                    org.bukkit.potion.PotionEffectType.SATURATION, 40, 0, false, false, true));
        }

        // Border final exata
        applyBorderFinal(ownerUUID, cx, cz, newSize);
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private void placeSquare(World world, int ox, int oz, int size,
                             Material floor, Material border) {
        int y = PlotManager.FLOOR_Y;
        for (int x = 0; x < size; x++)
            for (int z = 0; z < size; z++) {
                boolean isBorder = x == 0 || x == size-1 || z == 0 || z == size-1;
                world.getBlockAt(ox+x, y, oz+z).setType(isBorder ? border : floor, false);
            }
    }

    private void replaceOldBorderWithFloor(World world, int ox, int oz,
                                           int size, Material floor) {
        if (size <= 0) return;
        int y = PlotManager.FLOOR_Y;
        for (int i = 0; i < size; i++) {
            world.getBlockAt(ox+i,      y, oz).setType(floor, false);
            world.getBlockAt(ox+i,      y, oz+size-1).setType(floor, false);
            world.getBlockAt(ox,        y, oz+i).setType(floor, false);
            world.getBlockAt(ox+size-1, y, oz+i).setType(floor, false);
        }
    }

    private void applyBorderFinal(UUID ownerUUID, int cx, int cz, int size) {
        Player p = Bukkit.getPlayer(ownerUUID);
        if (p != null && p.isOnline())
            borderManager.showBorder(p, cx + 0.5, cz + 0.5, size);
    }

    private Material getMat(String key, Material def) {
        String name = plugin.getConfig().getString(key, def.name());
        try { return Material.valueOf(name.toUpperCase()); }
        catch (IllegalArgumentException e) { return def; }
    }
}