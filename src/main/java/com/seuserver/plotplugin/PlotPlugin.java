package com.seuserver.plotplugin;

import com.seuserver.plotplugin.api.PlotAPI;
import com.seuserver.plotplugin.animation.AnimationManager;
import com.seuserver.plotplugin.animation.MilestoneManager;
import com.seuserver.plotplugin.border.PlotBorderManager;
import com.seuserver.plotplugin.command.PlotCommand;
import com.seuserver.plotplugin.data.PlotStorage;
import com.seuserver.plotplugin.listener.PlotListener;
import com.seuserver.plotplugin.manager.PlotManager;
import com.seuserver.plotplugin.util.ChatUtil;
import org.bukkit.plugin.java.JavaPlugin;

public class PlotPlugin extends JavaPlugin {

    private PlotStorage       storage;
    private PlotManager       plotManager;
    private PlotBorderManager borderManager;
    private PlotListener      plotListener;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ChatUtil.init(this);

        storage       = new PlotStorage(this);
        borderManager = new PlotBorderManager(this);

        AnimationManager animation = new AnimationManager(this, borderManager);
        MilestoneManager milestone = new MilestoneManager(this);
        plotManager = new PlotManager(this, storage, animation, milestone, borderManager);

        storage.load();
        plotManager.init();

        PlotAPI.init(this);

        PlotCommand cmd = new PlotCommand(this, plotManager);
        getCommand("plot").setExecutor(cmd);
        getCommand("plot").setTabCompleter(cmd);

        plotListener = new PlotListener(this, plotManager, cmd);
        getServer().getPluginManager().registerEvents(plotListener, this);

        // Auto-save só quando há mudanças (dirty flag)
        getServer().getScheduler().runTaskTimerAsynchronously(
            this, storage::saveIfDirty, 6000L, 6000L);

        getLogger().info("PlotPlugin ativado! Plots: " + storage.count());
    }

    @Override
    public void onDisable() {
        if (storage != null) storage.save();
        getLogger().info("PlotPlugin desativado. Dados salvos.");
    }

    /** Chamado após /p admin reload para atualizar cache do mundo no listener. */
    public void refreshListenerWorldCache() {
        if (plotListener != null) plotListener.refreshWorldCache();
    }

    public PlotManager       getPlotManager()    { return plotManager; }
    public PlotStorage       getStorage()        { return storage; }
    public PlotBorderManager getBorderManager()  { return borderManager; }
}
