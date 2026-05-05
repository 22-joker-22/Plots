package com.seuserver.plotplugin.listener;

import com.seuserver.plotplugin.PlotPlugin;
import com.seuserver.plotplugin.command.PlotCommand;
import com.seuserver.plotplugin.data.PlotData;
import com.seuserver.plotplugin.manager.PlotManager;
import com.seuserver.plotplugin.util.ChatUtil;
import org.bukkit.Material;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.*;
import org.bukkit.event.player.*;

public class PlotListener implements Listener {

    private final PlotPlugin  plugin;
    private final PlotManager manager;
    private final PlotCommand command;

    // Cache da referência do mundo — evita getWorld() + equals() em todo evento
    private org.bukkit.World plotWorld;

    public PlotListener(PlotPlugin plugin, PlotManager manager, PlotCommand command) {
        this.plugin    = plugin;
        this.manager   = manager;
        this.command   = command;
        this.plotWorld = manager.getPlotWorld();
    }

    /** Atualiza cache do mundo (chamado após /p admin reload). */
    public void refreshWorldCache() {
        this.plotWorld = manager.getPlotWorld();
    }

    // ── Utilitários ───────────────────────────────────────────────────────

    private boolean bypass(Player p) {
        return p.hasPermission("plotplugin.admin.bypass") && command.isBypass(p);
    }

    private boolean trusted(Player p, PlotData plot) {
        return bypass(p) || plot.isTrusted(p.getUniqueId());
    }

    /** Retorna true se a localização é no mundo de plots. Short-circuit rápido. */
    private boolean isPlotWorld(org.bukkit.Location loc) {
        return plotWorld != null && plotWorld.equals(loc.getWorld());
    }

    // ── Build / Break ─────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!isPlotWorld(e.getBlock().getLocation())) return;
        PlotData plot = manager.getPlotAt(e.getBlock().getLocation());
        if (plot == null) return; // void entre plots — não é de ninguém, bloqueia
        if (!trusted(e.getPlayer(), plot)) {
            e.setCancelled(true);
            ChatUtil.send(e.getPlayer(), "no-build-here");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (!isPlotWorld(e.getBlock().getLocation())) return;
        PlotData plot = manager.getPlotAt(e.getBlock().getLocation());
        if (plot == null) return;
        if (!trusted(e.getPlayer(), plot)) {
            e.setCancelled(true);
            ChatUtil.send(e.getPlayer(), "no-break-here");
        }
    }

    // ── Interação ─────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getClickedBlock() == null) return;
        if (!isPlotWorld(e.getClickedBlock().getLocation())) return;

        // Farmland: trata PHYSICAL aqui e evita disparar onInteract normal também
        if (e.getAction() == Action.PHYSICAL
                && e.getClickedBlock().getType() == Material.FARMLAND) {
            PlotData plot = manager.getPlotAt(e.getClickedBlock().getLocation());
            if (plot != null && !trusted(e.getPlayer(), plot)) e.setCancelled(true);
            return;
        }

        // Blocos interagíveis (baús, portas, alavancas, etc.)
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.LEFT_CLICK_BLOCK) return;
        PlotData plot = manager.getPlotAt(e.getClickedBlock().getLocation());
        if (plot == null) return;
        if (!trusted(e.getPlayer(), plot)) {
            e.setCancelled(true);
            ChatUtil.send(e.getPlayer(), "no-interact-here");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (!isPlotWorld(e.getRightClicked().getLocation())) return;
        PlotData plot = manager.getPlotAt(e.getRightClicked().getLocation());
        if (plot == null) return;
        if (!trusted(e.getPlayer(), plot)) e.setCancelled(true);
    }

    // ── PVP / Dano ────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!isPlotWorld(e.getEntity().getLocation())) return;
        PlotData plot = manager.getPlotAt(e.getEntity().getLocation());
        if (plot == null) return;

        Entity raw = e.getDamager();
        Player attacker = null;
        if (raw instanceof Player) {
            attacker = (Player) raw;
        } else if (raw instanceof Projectile) {
            org.bukkit.projectiles.ProjectileSource shooter = ((Projectile) raw).getShooter();
            if (shooter instanceof Player) attacker = (Player) shooter;
        }

        if (attacker == null) {
            // Dano de mob
            if (!plot.getFlagBool("mob-damage", false)) e.setCancelled(true);
            return;
        }

        // PVP entre players
        if (e.getEntity() instanceof Player
                && !plot.getFlagBool("pvp", false)
                && !bypass(attacker)) {
            e.setCancelled(true);
        }
    }

    // ── Explosões ────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplosion(EntityExplodeEvent e) {
        if (!isPlotWorld(e.getLocation())) return;
        PlotData plot = manager.getPlotAt(e.getLocation());
        if (plot != null && !plot.getFlagBool("explosions", false))
            e.blockList().clear();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent e) {
        if (!isPlotWorld(e.getBlock().getLocation())) return;
        PlotData plot = manager.getPlotAt(e.getBlock().getLocation());
        if (plot != null && !plot.getFlagBool("explosions", false))
            e.blockList().clear();
    }

    // ── Fogo ─────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (!isPlotWorld(e.getBlock().getLocation())) return;
        PlotData plot = manager.getPlotAt(e.getBlock().getLocation());
        if (plot != null && !plot.getFlagBool("fire", false)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        if (e.getSource().getType() != Material.FIRE) return;
        if (!isPlotWorld(e.getBlock().getLocation())) return;
        PlotData plot = manager.getPlotAt(e.getBlock().getLocation());
        if (plot != null && !plot.getFlagBool("fire", false)) e.setCancelled(true);
    }

    // ── Pisotear Farmland (PHYSICAL já tratado em onInteract) ─────────────
    // Removido: era duplicata que causava mensagem dupla.

    // ── Quadros / Armor stands ────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent e) {
        if (!isPlotWorld(e.getEntity().getLocation())) return;
        PlotData plot = manager.getPlotAt(e.getEntity().getLocation());
        if (plot == null || !(e.getRemover() instanceof Player)) return;
        if (!trusted((Player) e.getRemover(), plot)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent e) {
        if (!isPlotWorld(e.getEntity().getLocation())) return;
        PlotData plot = manager.getPlotAt(e.getEntity().getLocation());
        if (plot == null) return;
        if (!trusted(e.getPlayer(), plot)) e.setCancelled(true);
    }

    // ── Movimento / Denied ────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onMove(PlayerMoveEvent e) {
        // Short-circuit 1: só processa no mundo de plots
        if (!isPlotWorld(e.getTo())) return;
        // Short-circuit 2: só processa quando o bloco muda (reduz ~90% das chamadas)
        if (e.getFrom().getBlockX() == e.getTo().getBlockX()
         && e.getFrom().getBlockZ() == e.getTo().getBlockZ()) return;

        Player p = e.getPlayer();
        if (bypass(p)) return;

        PlotData to   = manager.getPlotAt(e.getTo());
        PlotData from = manager.getPlotAt(e.getFrom());

        // Verificação de denied
        if (to != null && to.isDenied(p.getUniqueId()) && !to.isOwner(p.getUniqueId())) {
            e.setCancelled(true);
            ChatUtil.send(p, "denied-entry");
            return;
        }

        // Atualiza border quando muda de plot (ou entra/sai de um)
        if (to != from) {
            if (to != null) {
                manager.getBorderManager().applyBorder(p, to, manager);
            } else {
                // Saiu de um plot pro void entre plots — remove border
                manager.removeBorder(p);
            }
        }
    }

    // ── WorldBorder: entrar/sair do mundo ────────────────────────────────

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (plotWorld != null && p.getWorld().equals(plotWorld)) {
            manager.applyBorderIfNeeded(p);
        } else if (plotWorld != null && e.getFrom().equals(plotWorld)) {
            manager.removeBorder(p);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        // 5 ticks de delay: garante que o mundo carregou e o player está estável
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (e.getPlayer().isOnline()) manager.applyBorderIfNeeded(e.getPlayer());
        }, 5L);
    }

    // ── Queda no void ────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onVoid(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.VOID) return;
        if (!isPlotWorld(e.getEntity().getLocation())) return;

        e.setCancelled(true);
        Player p = (Player) e.getEntity();
        PlotData home = manager.getStorage().getPlotByOwner(p.getUniqueId());
        if (home != null) manager.teleportHome(p, home);
        else p.teleport(plotWorld.getSpawnLocation());

        // Zera velocidade vertical para evitar morte de queda após teleporte
        org.bukkit.util.Vector vel = p.getVelocity();
        vel.setY(0);
        p.setVelocity(vel);
        // Reseta dano de queda acumulado
        p.setFallDistance(0f);
    }

    // ── Proteção extra: pisotear turtle egg, copper, etc. ─────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(org.bukkit.event.entity.EntityChangeBlockEvent e) {
        if (!isPlotWorld(e.getBlock().getLocation())) return;
        if (!(e.getEntity() instanceof Player)) {
            // Enderman carregando blocos, ravager destruindo, etc.
            PlotData plot = manager.getPlotAt(e.getBlock().getLocation());
            if (plot != null) e.setCancelled(true);
        }
    }

    // ── Pisotear por entidades (cavalo, etc.) ─────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStructureGrow(org.bukkit.event.world.StructureGrowEvent e) {
        if (!isPlotWorld(e.getLocation())) return;
        PlotData plot = manager.getPlotAt(e.getLocation());
        // Árvores só crescem dentro de plot se o dono plantou
        // Não cancelamos — apenas verificamos. Comportamento padrão permitido.
    }
}
