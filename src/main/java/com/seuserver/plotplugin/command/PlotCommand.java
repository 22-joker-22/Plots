package com.seuserver.plotplugin.command;

import com.seuserver.plotplugin.PlotPlugin;
import com.seuserver.plotplugin.data.PlotData;
import com.seuserver.plotplugin.manager.PlotManager;
import com.seuserver.plotplugin.util.ChatUtil;
import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.stream.Collectors;

/**
 * /plot (alias /p /plots /is /ilha /plotar)
 *
 * ── Player ──────────────────────────────────────────────────────────────
 *  /p auto                          Reivindica plot
 *  /p home                          Vai ao seu plot
 *  /p visit   <jogador>             Visita plot de outro
 *  /p setspawn                      Define spawn do seu plot
 *  /p spawn                         Vai ao spawn do seu plot
 *  /p warp set <nome>               Cria warp no seu plot
 *  /p warp del <nome>               Remove warp
 *  /p warp <jogador> <nome>         Vai ao warp de um plot
 *  /p warps                         Lista warps do seu plot
 *  /p add    <jogador>              Adiciona membro (alias: trust)
 *  /p remove <jogador>              Remove membro (alias: untrust)
 *  /p kick   <jogador>              Expulsa do plot
 *  /p ban    <jogador>              Bane do plot (alias: deny)
 *  /p unban  <jogador>              Desbane (alias: undeny)
 *  /p members                       Lista membros
 *  /p clear                         Limpa construções (com confirmação)
 *  /p confirm                       Confirma ação perigosa
 *  /p delete                        Deleta o plot (com confirmação)
 *  /p biome  <biome>                Altera biome visual
 *  /p flag   <flag> <true|false>    Define flag
 *  /p flags                         Lista flags
 *  /p info   [jogador]              Info do plot atual ou de outro
 *  /p top                           Top 10 por tamanho
 *  /p help                          Ajuda
 *
 * ── Staff (/p admin) ────────────────────────────────────────────────────
 *  /p admin expand  <jogador> <prestígio>   Expande plot
 *  /p admin shrink  <jogador> <prestígio>   Diminui plot
 *  /p admin setsize <jogador> <tamanho>     Define tamanho exato
 *  /p admin delete  <jogador>               Deleta plot de outro
 *  /p admin clear   <jogador>               Limpa plot de outro
 *  /p admin tp      <jogador>               Vai ao plot de outro
 *  /p admin tphere  <jogador>               Puxa jogador ao seu plot
 *  /p admin move    <jogador> <destino>     Move plot para o de outro dono
 *  /p admin list    [página]                Lista todos os plots
 *  /p admin search  <jogador>               Busca plot por nome
 *  /p admin info    <jogador>               Info detalhado
 *  /p admin addmember <plot> <jogador>      Adiciona membro em qualquer plot
 *  /p admin lock    <jogador>               Trava plot (sem builds)
 *  /p admin unlock  <jogador>               Destrava plot
 *  /p admin bypass                          Toggle bypass de proteção
 *  /p admin reload                          Recarrega configs
 *  /p admin save                            Força save imediato
 *  /p admin stats                           Estatísticas gerais
 *  /p admin debug   <jogador>               Dump completo do plot
 */
public class PlotCommand implements CommandExecutor, TabCompleter {

    private final PlotPlugin  plugin;
    private final PlotManager manager;

    // Admins com bypass ativo nesta sessão
    private final Set<UUID> bypassActive = new HashSet<>();

    // Confirmações pendentes: UUID → ação confirmável
    private final Map<UUID, PendingAction> pendingConfirm = new HashMap<>();

    private static final Set<String> VALID_FLAGS = new LinkedHashSet<>(Arrays.asList(
        "pvp", "explosions", "mob-damage", "fire", "leaf-decay"
    ));

    private enum PendingAction { CLEAR, DELETE }

    public PlotCommand(PlotPlugin plugin, PlotManager manager) {
        this.plugin  = plugin;
        this.manager = manager;
    }

    public boolean isBypass(Player p) { return bypassActive.contains(p.getUniqueId()); }

    // ── Dispatch ──────────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) { sender.sendMessage("§cSomente jogadores."); return true; }
        Player p = (Player) sender;

        String sub = args.length > 0 ? args[0].toLowerCase() : "help";
        switch (sub) {
            case "auto":                       cmdAuto(p); break;
            case "home":                       cmdHome(p); break;
            case "visit":                      cmdVisit(p, args); break;
            case "setspawn":                   cmdSetSpawn(p); break;
            case "spawn":                      cmdSpawn(p); break;
            case "warp":                       cmdWarp(p, args); break;
            case "warps":                      cmdWarps(p); break;
            case "add": case "trust":          cmdAdd(p, args); break;
            case "remove": case "untrust":     cmdRemove(p, args); break;
            case "kick":                       cmdKick(p, args); break;
            case "ban": case "deny":           cmdDeny(p, args); break;
            case "unban": case "undeny":       cmdUndeny(p, args); break;
            case "members":                    cmdMembers(p); break;
            case "clear":                      cmdClear(p); break;
            case "delete":                     cmdDelete(p); break;
            case "confirm":                    cmdConfirm(p); break;
            case "biome":                      cmdBiome(p, args); break;
            case "flag":                       cmdFlag(p, args); break;
            case "flags":                      cmdFlags(p); break;
            case "info":                       cmdInfo(p, args); break;
            case "top":                        cmdTop(p); break;
            case "admin":                      cmdAdmin(p, args); break;
            default:                           sendHelp(p); break;
        }
        return true;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  PLAYER
    // ══════════════════════════════════════════════════════════════════════

    private void cmdAuto(Player p) {
        if (manager.getStorage().getPlotByOwner(p.getUniqueId()) != null) {
            ChatUtil.send(p, "already-has-plot"); return;
        }
        PlotData plot = manager.claimNextAvailable(p.getUniqueId(), p.getName());
        if (plot == null) { ChatUtil.send(p, "no-plots-available"); return; }
        ChatUtil.send(p, "plot-claimed");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) manager.teleportHome(p, plot);
        }, 3L);
    }

    private void cmdHome(Player p) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        manager.teleportHome(p, plot);
        ChatUtil.send(p, "home-tp");
    }

    private void cmdVisit(Player p, String[] args) {
        if (args.length < 2) { usage(p, "/p visit <jogador>"); return; }
        Player t = onlinePlayer(p, args[1]); if (t == null) return;
        PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
        if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
        if (plot.isDenied(p.getUniqueId()) && !isAdmin(p)) { ChatUtil.send(p, "denied-entry"); return; }
        manager.teleportCenter(p, plot);
        // Aplica border do plot visitado (2 ticks para garantir chunk carregado)
        org.bukkit.Bukkit.getScheduler().runTaskLater(manager.getPlugin(), () -> {
            if (p.isOnline()) manager.getBorderManager().applyBorder(p, plot, manager);
        }, 2L);
        ChatUtil.send(p, "visit-tp", map("player", t.getName()));
    }

    private void cmdSetSpawn(Player p) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        PlotData here = manager.getPlotAt(p.getLocation());
        if (here == null || !here.isOwner(p.getUniqueId())) { ChatUtil.send(p, "not-in-plot"); return; }
        Location loc = p.getLocation();
        plot.setCustomSpawn(loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
        manager.getStorage().markDirty();
        manager.getStorage().save();
        ChatUtil.send(p, "spawn-set");
    }

    private void cmdSpawn(Player p) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        if (!plot.hasCustomSpawn()) ChatUtil.send(p, "spawn-not-set");
        manager.teleportHome(p, plot);
    }

    private void cmdWarp(Player p, String[] args) {
        if (args.length < 2) { usage(p, "/p warp set <nome> | /p warp del <nome> | /p warp <jogador> <nome>"); return; }

        if (args[1].equalsIgnoreCase("set")) {
            if (args.length < 3) { usage(p, "/p warp set <nome>"); return; }
            PlotData plot = ownPlot(p); if (plot == null) return;
            PlotData here = manager.getPlotAt(p.getLocation());
            if (here == null || !here.isOwner(p.getUniqueId())) { ChatUtil.send(p, "not-in-plot"); return; }
            Location loc = p.getLocation();
            plot.setWarp(args[2], loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
            manager.getStorage().markDirty();
            manager.getStorage().save();
            ChatUtil.send(p, "warp-set", map("name", args[2]));

        } else if (args[1].equalsIgnoreCase("del") || args[1].equalsIgnoreCase("delete")) {
            if (args.length < 3) { usage(p, "/p warp del <nome>"); return; }
            PlotData plot = ownPlot(p); if (plot == null) return;
            if (!plot.removeWarp(args[2])) { ChatUtil.send(p, "warp-not-found", map("name", args[2])); return; }
            manager.getStorage().markDirty();
            manager.getStorage().save();
            ChatUtil.send(p, "warp-deleted", map("name", args[2]));

        } else {
            if (args.length < 3) { usage(p, "/p warp <jogador> <nome>"); return; }
            Player t = onlinePlayer(p, args[1]); if (t == null) return;
            PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
            if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
            if (plot.isDenied(p.getUniqueId()) && !isAdmin(p)) { ChatUtil.send(p, "denied-entry"); return; }
            if (plot.getWarp(args[2]) == null) { ChatUtil.send(p, "warp-not-found", map("name", args[2])); return; }
            manager.teleportWarp(p, plot, args[2]);
            ChatUtil.send(p, "warp-tp", map("name", args[2]));
        }
    }

    private void cmdWarps(Player p) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        if (plot.getWarps().isEmpty()) { p.sendMessage(pref() + "§7Nenhum warp definido."); return; }
        p.sendMessage(pref() + "§6Warps do seu plot §8(" + plot.getWarps().size() + ")§6:");
        plot.getWarps().keySet().forEach(w -> p.sendMessage("  §7» §e" + w));
    }

    private void cmdAdd(Player p, String[] args) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        if (args.length < 2) { usage(p, "/p add <jogador>"); return; }

        // Suporta jogadores offline também
        UUID targetUUID = resolveUUID(args[1]);
        if (targetUUID == null) { ChatUtil.send(p, "player-not-online"); return; }
        if (targetUUID.equals(p.getUniqueId())) { p.sendMessage(pref() + "§cVocê não pode adicionar a si mesmo."); return; }
        if (plot.isMember(targetUUID)) { ChatUtil.send(p, "member-already", map("player", args[1])); return; }

        plot.getMembers().add(targetUUID);
        manager.getStorage().markDirty();
        manager.getStorage().save();
        ChatUtil.send(p, "member-added", map("player", args[1]));

        // Notifica se estiver online
        Player t = Bukkit.getPlayer(targetUUID);
        if (t != null && t.isOnline()) ChatUtil.send(t, "you-were-added", map("owner", p.getName()));
    }

    private void cmdRemove(Player p, String[] args) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        if (args.length < 2) { usage(p, "/p remove <jogador>"); return; }
        UUID uid = resolveUUID(args[1]);
        if (uid == null || !plot.isMember(uid)) { ChatUtil.send(p, "member-not-found", map("player", args[1])); return; }
        plot.getMembers().remove(uid);
        manager.getStorage().markDirty();
        manager.getStorage().save();
        ChatUtil.send(p, "member-removed", map("player", args[1]));
    }

    private void cmdKick(Player p, String[] args) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        if (args.length < 2) { usage(p, "/p kick <jogador>"); return; }
        Player t = onlinePlayer(p, args[1]); if (t == null) return;
        if (plot.isOwner(t.getUniqueId())) return;
        PlotData here = manager.getPlotAt(t.getLocation());
        if (here == null || !here.isOwner(p.getUniqueId())) {
            p.sendMessage(pref() + "§c" + t.getName() + " não está no seu plot."); return;
        }
        t.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
        ChatUtil.send(p, "player-kicked", map("player", t.getName()));
        ChatUtil.send(t, "you-were-kicked", map("owner", p.getName()));
    }

    private void cmdDeny(Player p, String[] args) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        if (args.length < 2) { usage(p, "/p ban <jogador>"); return; }
        Player t = onlinePlayer(p, args[1]); if (t == null) return;
        if (plot.isOwner(t.getUniqueId())) { p.sendMessage(pref() + "§cVocê não pode banir o dono."); return; }
        if (plot.isDenied(t.getUniqueId())) { ChatUtil.send(p, "already-denied", map("player", t.getName())); return; }
        plot.getDenied().add(t.getUniqueId());
        plot.getMembers().remove(t.getUniqueId());
        manager.getStorage().markDirty();
        manager.getStorage().save();
        PlotData here = manager.getPlotAt(t.getLocation());
        if (here != null && here.isOwner(p.getUniqueId()))
            t.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
        ChatUtil.send(p, "player-denied", map("player", t.getName()));
        ChatUtil.send(t, "you-were-denied", map("owner", p.getName()));
    }

    private void cmdUndeny(Player p, String[] args) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        if (args.length < 2) { usage(p, "/p unban <jogador>"); return; }
        UUID uid = resolveUUID(args[1]);
        if (uid == null || !plot.isDenied(uid)) { ChatUtil.send(p, "not-denied", map("player", args[1])); return; }
        plot.getDenied().remove(uid);
        manager.getStorage().markDirty();
        manager.getStorage().save();
        ChatUtil.send(p, "player-undenied", map("player", args[1]));
    }

    private void cmdMembers(Player p) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        if (plot.getMembers().isEmpty()) { p.sendMessage(pref() + "§7Nenhum membro."); return; }
        p.sendMessage(pref() + "§6Membros §8(" + plot.getMembers().size() + ")§6:");
        plot.getMembers().forEach(u -> {
            OfflinePlayer op = Bukkit.getOfflinePlayer(u);
            String name = op.getName() != null ? op.getName() : u.toString();
            boolean online = op.isOnline();
            p.sendMessage("  §7» " + (online ? "§a" : "§7") + name);
        });
    }

    private void cmdClear(Player p) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        pendingConfirm.put(p.getUniqueId(), PendingAction.CLEAR);
        p.sendMessage(pref() + "§c§lAtenção! §7Isso vai apagar §ctodas as construções §7do seu plot.");
        p.sendMessage(pref() + "§eDigite §f/p confirm §epara confirmar. §8(Expira em 15s)");
        Bukkit.getScheduler().runTaskLater(plugin, () ->
            pendingConfirm.remove(p.getUniqueId()), 300L);
    }

    private void cmdDelete(Player p) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        pendingConfirm.put(p.getUniqueId(), PendingAction.DELETE);
        p.sendMessage(pref() + "§c§lAtenção! §7Isso vai §cDELETAR §7seu plot §cpermanentemente§7.");
        p.sendMessage(pref() + "§eDigite §f/p confirm §epara confirmar. §8(Expira em 15s)");
        Bukkit.getScheduler().runTaskLater(plugin, () ->
            pendingConfirm.remove(p.getUniqueId()), 300L);
    }

    private void cmdConfirm(Player p) {
        PendingAction action = pendingConfirm.remove(p.getUniqueId());
        if (action == null) { p.sendMessage(pref() + "§cNenhuma ação pendente."); return; }
        PlotData plot = ownPlot(p); if (plot == null) return;

        if (action == PendingAction.CLEAR) {
            manager.clearPlot(plot, () ->
                Bukkit.getScheduler().runTask(plugin, () -> ChatUtil.send(p, "plot-cleared")));
            p.sendMessage(pref() + "§7Limpando plot...");

        } else if (action == PendingAction.DELETE) {
            manager.clearPlot(plot, () -> {
                manager.wipePlotFloor(plot);
                manager.getStorage().removePlot(plot);
                // removePlot já chama markDirty
                manager.getStorage().save();
            });
            if (p.getWorld().equals(manager.getPlotWorld()))
                p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
            manager.removeBorder(p);
            ChatUtil.send(p, "plot-deleted");
        }
    }

    private void cmdBiome(Player p, String[] args) {
        if (!p.hasPermission("plotplugin.biome")) { ChatUtil.send(p, "no-permission"); return; }
        PlotData plot = ownPlot(p); if (plot == null) return;
        if (args.length < 2) {
            p.sendMessage(pref() + "§eUso: /p biome <BIOME>");
            p.sendMessage(pref() + "§7Ex: §fPLAINS, DESERT, JUNGLE, SNOWY_PLAINS");
            return;
        }
        Biome biome;
        try { biome = Biome.valueOf(args[1].toUpperCase()); }
        catch (IllegalArgumentException e) { p.sendMessage(pref() + "§cBiome inválido: §f" + args[1]); return; }

        World world = manager.getPlotWorld();
        if (world == null) return;
        int[] org = manager.plotOrigin(plot);
        int   size = plot.getCurrentSize();
        Biome finalBiome = biome;

        Bukkit.getScheduler().runTask(plugin, () -> {
            for (int x = org[0]; x < org[0] + size; x++)
                for (int z = org[1]; z < org[1] + size; z++)
                    for (int y = 60; y <= 80; y++)
                        world.setBiome(x, y, z, finalBiome);
        });
        ChatUtil.send(p, "biome-set", map("biome", biome.name()));
    }

    private void cmdFlag(Player p, String[] args) {
        PlotData plot = ownPlot(p); if (plot == null) return;
        if (args.length < 3) { cmdFlags(p); return; }
        String flag = args[1].toLowerCase();
        if (!VALID_FLAGS.contains(flag)) { ChatUtil.send(p, "flag-invalid", map("flags", String.join(", ", VALID_FLAGS))); return; }
        if (flag.equals("pvp") && !p.hasPermission("plotplugin.flag.pvp")) { ChatUtil.send(p, "no-permission"); return; }
        String val = args[2].toLowerCase();
        if (!val.equals("true") && !val.equals("false")) { usage(p, "/p flag " + flag + " <true|false>"); return; }
        plot.getFlags().put(flag, val);
        manager.getStorage().markDirty();
        manager.getStorage().save();
        ChatUtil.send(p, "flag-set", map("flag", flag, "value", val));
    }

    private void cmdFlags(Player p) {
        PlotData plot = manager.getStorage().getPlotByOwner(p.getUniqueId());
        p.sendMessage(pref() + "§6Flags disponíveis:");
        VALID_FLAGS.forEach(f -> {
            String cur = (plot != null) ? plot.getFlag(f) : null;
            String val = cur != null ? (cur.equals("true") ? "§atrue" : "§cfalse") : "§8padrão";
            p.sendMessage("  §e" + f + " §8» " + val);
        });
    }

    private void cmdInfo(Player p, String[] args) {
        PlotData plot;
        if (args.length >= 2) {
            Player t = Bukkit.getPlayerExact(args[1]);
            if (t == null) { ChatUtil.send(p, "player-not-online"); return; }
            plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
            if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
        } else {
            plot = manager.getPlotAt(p.getLocation());
            if (plot == null) { ChatUtil.send(p, "not-in-plot"); return; }
        }
        p.sendMessage(ChatUtil.color("&8&m                                        "));
        p.sendMessage(pref() + "§6Dono: §f"      + plot.getOwnerName());
        p.sendMessage(pref() + "§6Prestígio: §f"  + plot.getPrestigeLevel());
        p.sendMessage(pref() + "§6Tamanho: §f"    + plot.getCurrentSize() + "x" + plot.getCurrentSize());
        p.sendMessage(pref() + "§6Grid: §f("      + plot.getGridX() + ", " + plot.getGridZ() + ")");
        p.sendMessage(pref() + "§6Membros: §f"    + plot.getMembers().size());
        p.sendMessage(pref() + "§6Banidos: §f"    + plot.getDenied().size());
        p.sendMessage(pref() + "§6Warps: §f"      + String.join(", ", plot.getWarps().keySet()));
        if (!plot.getFlags().isEmpty())
            p.sendMessage(pref() + "§6Flags: §f"  + plot.getFlags());
        p.sendMessage(ChatUtil.color("&8&m                                        "));
    }

    private void cmdTop(Player p) {
        List<PlotData> sorted = manager.getStorage().getAllPlots().stream()
            .sorted(Comparator.comparingInt(PlotData::getCurrentSize).reversed())
            .limit(10).collect(Collectors.toList());
        p.sendMessage(pref() + "§6Top 10 Plots:");
        for (int i = 0; i < sorted.size(); i++) {
            PlotData d = sorted.get(i);
            String medal = i == 0 ? "§6#1" : i == 1 ? "§7#2" : i == 2 ? "§c#3" : "§f#" + (i+1);
            p.sendMessage("  " + medal + " §f" + d.getOwnerName()
                + " §8» §e" + d.getCurrentSize() + "x" + d.getCurrentSize()
                + " §8[P" + d.getPrestigeLevel() + "]");
        }
        if (sorted.isEmpty()) p.sendMessage("  §7Nenhum plot encontrado.");
    }

    // ══════════════════════════════════════════════════════════════════════
    //  STAFF
    // ══════════════════════════════════════════════════════════════════════

    private void cmdAdmin(Player p, String[] args) {
        if (!isAdmin(p)) { ChatUtil.send(p, "no-permission"); return; }
        if (args.length < 2) { sendAdminHelp(p); return; }

        switch (args[1].toLowerCase()) {

            case "expand": {
                if (args.length < 4) { usage(p, "/p admin expand <jogador> <prestígio>"); return; }
                Player t = onlinePlayer(p, args[2]); if (t == null) return;
                int pr = parseInt(args[3], -1);
                if (pr < 0) { usage(p, "prestígio inválido"); return; }
                boolean ok = manager.expandPlot(t.getUniqueId(), pr);
                p.sendMessage(pref() + (ok
                    ? "§aPlot de §f" + t.getName() + " §aexpandido → prestígio §e" + pr
                    : "§cFalha: sem plot, já no tamanho ou prestígio inválido."));
                break;
            }

            case "shrink": {
                if (args.length < 4) { usage(p, "/p admin shrink <jogador> <prestígio>"); return; }
                Player t = onlinePlayer(p, args[2]); if (t == null) return;
                PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
                if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
                int pr = parseInt(args[3], -1);
                if (pr < 0) { usage(p, "prestígio inválido"); return; }
                int newSize = manager.getSizeForPrestige(pr);
                if (newSize >= plot.getCurrentSize()) { p.sendMessage(pref() + "§cNovo tamanho não é menor que o atual."); return; }
                plot.setCurrentSize(newSize);
                plot.setPrestigeLevel(pr);
                manager.getStorage().markDirty();
                manager.getStorage().save();
                manager.regeneratePlot(plot);
                p.sendMessage(pref() + "§aPlot de §f" + t.getName() + " §areduziido para §e" + newSize + "x" + newSize);
                break;
            }

            case "setsize": {
                if (args.length < 4) { usage(p, "/p admin setsize <jogador> <tamanho>"); return; }
                Player t = onlinePlayer(p, args[2]); if (t == null) return;
                PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
                if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
                int size = parseInt(args[3], -1);
                if (size < 1 || size % 2 == 0) { usage(p, "tamanho deve ser ímpar ≥ 1"); return; }
                int oldSize = plot.getCurrentSize();
                int[] oldOrg = manager.plotOrigin(plot);
                plot.setCurrentSize(size);
                manager.getStorage().markDirty();
                manager.getStorage().save();
                int[] newOrg = manager.plotOrigin(plot);
                manager.getAnimation().animateExpansion(plot, oldSize, newOrg[0], newOrg[1],
                    manager.getPlotWorld(), t.getUniqueId());
                p.sendMessage(pref() + "§aPlot de §f" + t.getName() + " §adefinido para §e" + size + "x" + size);
                break;
            }

            case "delete": {
                if (args.length < 3) { usage(p, "/p admin delete <jogador>"); return; }
                Player t = onlinePlayer(p, args[2]); if (t == null) return;
                PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
                if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
                manager.clearPlot(plot, () -> {
                    manager.wipePlotFloor(plot);
                    manager.getStorage().removePlot(plot);
                    manager.getStorage().save();
                });
                if (t.getWorld().equals(manager.getPlotWorld()))
                    t.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
                manager.removeBorder(t);
                p.sendMessage(pref() + "§aPlot de §f" + t.getName() + " §adeletado.");
                break;
            }

            case "clear": {
                if (args.length < 3) { usage(p, "/p admin clear <jogador>"); return; }
                Player t = onlinePlayer(p, args[2]); if (t == null) return;
                PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
                if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
                manager.clearPlot(plot, () ->
                    Bukkit.getScheduler().runTask(plugin, () ->
                        p.sendMessage(pref() + "§aPlot de §f" + t.getName() + " §alimpo.")));
                p.sendMessage(pref() + "§7Limpando...");
                break;
            }

            case "tp": {
                if (args.length < 3) { usage(p, "/p admin tp <jogador>"); return; }
                Player t = onlinePlayer(p, args[2]); if (t == null) return;
                PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
                if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
                manager.teleportCenter(p, plot);
                final PlotData tpPlot = plot;
                org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (p.isOnline()) manager.getBorderManager().applyBorder(p, tpPlot, manager);
                }, 2L);
                p.sendMessage(pref() + "§aTeleportado ao plot de §f" + t.getName());
                break;
            }

            case "tphere": {
                if (args.length < 3) { usage(p, "/p admin tphere <jogador>"); return; }
                Player t = onlinePlayer(p, args[2]); if (t == null) return;
                PlotData myPlot = manager.getStorage().getPlotByOwner(p.getUniqueId());
                if (myPlot == null) { ChatUtil.send(p, "no-plot"); return; }
                manager.teleportCenter(t, myPlot);
                p.sendMessage(pref() + "§a" + t.getName() + " §apuxado ao seu plot.");
                t.sendMessage(pref() + "§aVocê foi puxado ao plot de §e" + p.getName());
                break;
            }

            case "list": {
                int page = args.length >= 3 ? parseInt(args[2], 1) : 1;
                List<PlotData> all = new ArrayList<>(manager.getStorage().getAllPlots());
                all.sort(Comparator.comparing(PlotData::getOwnerName));
                int pages = (int) Math.ceil(all.size() / 10.0);
                int start = (page - 1) * 10;
                int end   = Math.min(start + 10, all.size());
                p.sendMessage(pref() + "§6Plots §8[" + page + "/" + Math.max(1, pages) + "]§6:");
                for (int i = start; i < end; i++) {
                    PlotData d = all.get(i);
                    p.sendMessage("  §7" + (i+1) + ". §f" + d.getOwnerName()
                        + " §8» §e" + d.getCurrentSize() + "x" + d.getCurrentSize()
                        + " §8[P" + d.getPrestigeLevel() + "] §8(" + d.getGridX() + "," + d.getGridZ() + ")");
                }
                if (all.isEmpty()) p.sendMessage("  §7Nenhum plot.");
                break;
            }

            case "search": {
                if (args.length < 3) { usage(p, "/p admin search <jogador>"); return; }
                String query = args[2].toLowerCase();
                manager.getStorage().getAllPlots().stream()
                    .filter(d -> d.getOwnerName().toLowerCase().contains(query))
                    .forEach(d -> p.sendMessage("  §7» §f" + d.getOwnerName()
                        + " §8» §e" + d.getCurrentSize() + "x" + d.getCurrentSize()
                        + " §8(" + d.getGridX() + "," + d.getGridZ() + ")"));
                break;
            }

            case "info": {
                if (args.length < 3) { usage(p, "/p admin info <jogador>"); return; }
                Player t = onlinePlayer(p, args[2]); if (t == null) return;
                PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
                if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
                int[] org = manager.plotOrigin(plot);
                p.sendMessage(pref() + "§6" + plot);
                p.sendMessage(pref() + "§7Origem: §f(" + org[0] + ", " + org[1] + ")");
                p.sendMessage(pref() + "§7Membros: §f" + plot.getMembers().size()
                    + " §7| Banidos: §f" + plot.getDenied().size()
                    + " §7| Warps: §f" + plot.getWarps().size()
                    + " §7| Flags: §f" + plot.getFlags());
                break;
            }

            case "debug": {
                if (args.length < 3) { usage(p, "/p admin debug <jogador>"); return; }
                Player t = onlinePlayer(p, args[2]); if (t == null) return;
                PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
                if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
                int[] org = manager.plotOrigin(plot);
                p.sendMessage("§8[DEBUG] §f" + plot);
                p.sendMessage("§8» §7maxSlot/cell: §f"
                    + plugin.getConfig().getInt("max-slot-size") + " / "
                    + (plugin.getConfig().getInt("max-slot-size") + plugin.getConfig().getInt("cell-gap")));
                p.sendMessage("§8» §7Origem mundo: §f(" + org[0] + ", " + org[1] + ")");
                p.sendMessage("§8» §7Membros: §f" + plot.getMembers());
                p.sendMessage("§8» §7Banidos: §f" + plot.getDenied());
                p.sendMessage("§8» §7Flags: §f" + plot.getFlags());
                p.sendMessage("§8» §7Warps: §f" + plot.getWarps().keySet());
                p.sendMessage("§8» §7CustomSpawn: §f" + plot.hasCustomSpawn());
                p.sendMessage("§8» §7Storage dirty: §f" + manager.getStorage().isDirty());
                break;
            }

            case "lock": {
                if (args.length < 3) { usage(p, "/p admin lock <jogador>"); return; }
                Player t = onlinePlayer(p, args[2]); if (t == null) return;
                PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
                if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
                plot.getFlags().put("locked", "true");
                manager.getStorage().markDirty();
                manager.getStorage().save();
                p.sendMessage(pref() + "§aPlot de §f" + t.getName() + " §atravado.");
                t.sendMessage(pref() + "§cSeu plot foi travado por um administrador.");
                break;
            }

            case "unlock": {
                if (args.length < 3) { usage(p, "/p admin unlock <jogador>"); return; }
                Player t = onlinePlayer(p, args[2]); if (t == null) return;
                PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
                if (plot == null) { p.sendMessage(pref() + "§c" + t.getName() + " não tem plot."); return; }
                plot.getFlags().remove("locked");
                manager.getStorage().markDirty();
                manager.getStorage().save();
                p.sendMessage(pref() + "§aPlot de §f" + t.getName() + " §adestravado.");
                t.sendMessage(pref() + "§aSeu plot foi destravado.");
                break;
            }

            case "bypass": {
                if (bypassActive.contains(p.getUniqueId())) {
                    bypassActive.remove(p.getUniqueId());
                    ChatUtil.send(p, "bypass-off");
                } else {
                    bypassActive.add(p.getUniqueId());
                    ChatUtil.send(p, "bypass-on");
                }
                break;
            }

            case "reload": {
                plugin.reloadConfig();
                manager.reloadConfig();
                manager.getMilestone().reload();
                // Atualiza cache do mundo no listener
                plugin.refreshListenerWorldCache();
                ChatUtil.send(p, "configs-reloaded");
                break;
            }

            case "save": {
                manager.getStorage().save();
                p.sendMessage(pref() + "§aSalvo com sucesso.");
                break;
            }

            case "stats": {
                Collection<PlotData> all = manager.getStorage().getAllPlots();
                int total   = all.size();
                int maxSize = all.stream().mapToInt(PlotData::getCurrentSize).max().orElse(0);
                int avgSize = total > 0 ? (int) all.stream().mapToInt(PlotData::getCurrentSize).average().orElse(0) : 0;
                long locked = all.stream().filter(d -> "true".equals(d.getFlag("locked"))).count();
                p.sendMessage(pref() + "§6Estatísticas do PlotPlugin:");
                p.sendMessage("  §7Total de plots: §f" + total);
                p.sendMessage("  §7Maior plot: §f" + maxSize + "x" + maxSize);
                p.sendMessage("  §7Tamanho médio: §f" + avgSize + "x" + avgSize);
                p.sendMessage("  §7Plots travados: §f" + locked);
                p.sendMessage("  §7Admins em bypass: §f" + bypassActive.size());
                p.sendMessage("  §7Storage dirty: §f" + manager.getStorage().isDirty());
                break;
            }

            default: sendAdminHelp(p);
        }
    }

    // ── Help ──────────────────────────────────────────────────────────────

    private void sendHelp(Player p) {
        p.sendMessage(ChatUtil.color("&8&m──────────────&r &6&lPlots &7— Ajuda &8&m──────────────"));
        p.sendMessage(ChatUtil.color("  &e/p auto &7» Reivindica um plot"));
        p.sendMessage(ChatUtil.color("  &e/p home &7» Vai ao seu plot"));
        p.sendMessage(ChatUtil.color("  &e/p visit &f<jogador> &7» Visita plot de outro"));
        p.sendMessage(ChatUtil.color("  &e/p setspawn &7» Define spawn do plot aqui"));
        p.sendMessage(ChatUtil.color("  &e/p warp set/del &f<nome> &7» Gerencia warps"));
        p.sendMessage(ChatUtil.color("  &e/p warps &7» Lista seus warps"));
        p.sendMessage(ChatUtil.color("  &e/p add/remove &f<jogador> &7» Membros"));
        p.sendMessage(ChatUtil.color("  &e/p ban/unban &f<jogador> &7» Banidos"));
        p.sendMessage(ChatUtil.color("  &e/p members &7» Lista membros"));
        p.sendMessage(ChatUtil.color("  &e/p clear &7» Limpa construções"));
        p.sendMessage(ChatUtil.color("  &e/p delete &7» Deleta o plot"));
        p.sendMessage(ChatUtil.color("  &e/p confirm &7» Confirma ação perigosa"));
        p.sendMessage(ChatUtil.color("  &e/p biome &f<biome> &7» Altera biome"));
        p.sendMessage(ChatUtil.color("  &e/p flag &f<flag> <true|false> &7» Flags"));
        p.sendMessage(ChatUtil.color("  &e/p info &f[jogador] &7» Info do plot"));
        p.sendMessage(ChatUtil.color("  &e/p top &7» Top 10 plots"));
        if (isAdmin(p)) p.sendMessage(ChatUtil.color("  &c/p admin &7» Comandos de staff"));
        p.sendMessage(ChatUtil.color("&8&m───────────────────────────────────────────"));
    }

    private void sendAdminHelp(Player p) {
        p.sendMessage(ChatUtil.color("&8&m────────────&r &c&lAdmin &7— Comandos &8&m────────────"));
        p.sendMessage(ChatUtil.color("  &c/p admin expand &f<jogador> <prestígio>"));
        p.sendMessage(ChatUtil.color("  &c/p admin shrink &f<jogador> <prestígio>"));
        p.sendMessage(ChatUtil.color("  &c/p admin setsize &f<jogador> <tamanho>"));
        p.sendMessage(ChatUtil.color("  &c/p admin delete/clear &f<jogador>"));
        p.sendMessage(ChatUtil.color("  &c/p admin tp &f<jogador> &7» Ir ao plot"));
        p.sendMessage(ChatUtil.color("  &c/p admin tphere &f<jogador> &7» Puxar ao seu plot"));
        p.sendMessage(ChatUtil.color("  &c/p admin list &f[pág] &7» Listar todos"));
        p.sendMessage(ChatUtil.color("  &c/p admin search &f<nome> &7» Buscar por nome"));
        p.sendMessage(ChatUtil.color("  &c/p admin info/debug &f<jogador>"));
        p.sendMessage(ChatUtil.color("  &c/p admin lock/unlock &f<jogador>"));
        p.sendMessage(ChatUtil.color("  &c/p admin bypass &7» Toggle bypass"));
        p.sendMessage(ChatUtil.color("  &c/p admin stats &7» Estatísticas"));
        p.sendMessage(ChatUtil.color("  &c/p admin save &7» Salvar agora"));
        p.sendMessage(ChatUtil.color("  &c/p admin reload &7» Recarregar config"));
        p.sendMessage(ChatUtil.color("&8&m───────────────────────────────────────────"));
    }

    // ── Tab Complete ──────────────────────────────────────────────────────

    private static final List<String> PLAYER_SUBS = Arrays.asList(
        "auto","home","visit","setspawn","spawn","warp","warps",
        "add","remove","trust","untrust","kick","ban","unban","deny","undeny",
        "members","clear","delete","confirm","biome","flag","flags","info","top","help"
    );
    private static final List<String> ADMIN_SUBS = Arrays.asList(
        "expand","shrink","setsize","delete","clear","tp","tphere",
        "list","search","info","debug","lock","unlock","bypass","stats","save","reload"
    );

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!(sender instanceof Player)) return Collections.emptyList();
        Player p = (Player) sender;
        List<String> r = new ArrayList<>();

        if (args.length == 1) {
            List<String> all = new ArrayList<>(PLAYER_SUBS);
            if (isAdmin(p)) all.add("admin");
            return filter(all, args[0]);
        }

        switch (args[0].toLowerCase()) {
            case "visit": case "add": case "trust": case "remove": case "untrust":
            case "kick":  case "ban": case "deny":  case "unban":  case "undeny":
            case "info":
                if (args.length == 2) return onlinePlayers(args[1]);
                break;
            case "warp":
                if (args.length == 2) {
                    r = filter(Arrays.asList("set","del"), args[1]);
                    r.addAll(onlinePlayers(args[1]));
                } else if (args.length == 3) {
                    Player t = Bukkit.getPlayerExact(args[1]);
                    if (t != null) {
                        PlotData plot = manager.getStorage().getPlotByOwner(t.getUniqueId());
                        if (plot != null) return filter(new ArrayList<>(plot.getWarps().keySet()), args[2]);
                    }
                }
                return r;
            case "flag":
                if (args.length == 2) return filter(new ArrayList<>(VALID_FLAGS), args[1]);
                if (args.length == 3) return filter(Arrays.asList("true","false"), args[2]);
                break;
            case "biome":
                if (args.length == 2)
                    return filter(Arrays.stream(Biome.values()).map(Biome::name)
                        .collect(Collectors.toList()), args[1]);
                break;
            case "admin":
                if (!isAdmin(p)) break;
                if (args.length == 2) return filter(ADMIN_SUBS, args[1]);
                if (args.length == 3) {
                    switch (args[1].toLowerCase()) {
                        case "expand": case "shrink": case "setsize": case "delete":
                        case "clear":  case "tp":     case "tphere":  case "info":
                        case "debug":  case "lock":   case "unlock":  case "search":
                            return onlinePlayers(args[2]);
                    }
                }
                if (args.length == 4 && args[1].equalsIgnoreCase("expand")) {
                    for (int i = 0; i <= manager.getMaxPrestige(); i++)
                        if (String.valueOf(i).startsWith(args[3])) r.add(String.valueOf(i));
                    return r;
                }
                break;
        }
        return r;
    }

    // ── Utilitários internos ──────────────────────────────────────────────

    private PlotData ownPlot(Player p) {
        PlotData d = manager.getStorage().getPlotByOwner(p.getUniqueId());
        if (d == null) ChatUtil.send(p, "no-plot");
        return d;
    }

    private Player onlinePlayer(Player p, String name) {
        Player t = Bukkit.getPlayerExact(name);
        if (t == null) { ChatUtil.send(p, "player-not-online"); return null; }
        return t;
    }

    private UUID resolveUUID(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online.getUniqueId();
        OfflinePlayer op = Bukkit.getOfflinePlayer(name);
        return op.hasPlayedBefore() ? op.getUniqueId() : null;
    }

    private boolean isAdmin(Player p) { return p.hasPermission("plotplugin.admin"); }
    private void usage(Player p, String u) { p.sendMessage(pref() + "§eUso: §f" + u); }
    private String pref() { return ChatUtil.prefix(); }

    private static Map<String, String> map(String... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i+1 < kv.length; i+=2) m.put(kv[i], kv[i+1]);
        return m;
    }

    private int parseInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return def; }
    }

    private List<String> filter(List<String> list, String prefix) {
        return list.stream().filter(s -> s.toLowerCase().startsWith(prefix.toLowerCase()))
            .collect(Collectors.toList());
    }

    private List<String> onlinePlayers(String prefix) {
        return Bukkit.getOnlinePlayers().stream().map(Player::getName)
            .filter(n -> n.toLowerCase().startsWith(prefix.toLowerCase()))
            .collect(Collectors.toList());
    }

    // Necessário para Collection no stats
    
}
