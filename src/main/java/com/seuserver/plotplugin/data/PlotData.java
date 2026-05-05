package com.seuserver.plotplugin.data;

import java.util.*;

public class PlotData {

    private final UUID owner;
    private String ownerName;
    private final int gridX;
    private final int gridZ;
    private int currentSize;
    private int prestigeLevel;

    // Spawn personalizado dentro do plot
    private boolean hasCustomSpawn = false;
    private double spawnX, spawnY, spawnZ;
    private float spawnYaw, spawnPitch;

    // Warps do plot (nome → coordenadas no mundo)
    private final Map<String, double[]> warps = new LinkedHashMap<>();

    private final Set<UUID> members = new HashSet<>();
    private final Set<UUID> denied  = new HashSet<>();
    private final Map<String, String> flags = new HashMap<>();

    public PlotData(UUID owner, String ownerName, int gridX, int gridZ, int currentSize, int prestigeLevel) {
        this.owner         = owner;
        this.ownerName     = ownerName;
        this.gridX         = gridX;
        this.gridZ         = gridZ;
        this.currentSize   = currentSize;
        this.prestigeLevel = prestigeLevel;
    }

    // ── Getters / Setters ──────────────────────────────────────────────────

    public UUID   getOwner()        { return owner; }
    public String getOwnerName()    { return ownerName; }
    public void   setOwnerName(String n) { ownerName = n; }

    public int getGridX()           { return gridX; }
    public int getGridZ()           { return gridZ; }

    public int getCurrentSize()     { return currentSize; }
    public void setCurrentSize(int s) { currentSize = s; }

    public int getPrestigeLevel()   { return prestigeLevel; }
    public void setPrestigeLevel(int p) { prestigeLevel = p; }

    public Set<UUID>           getMembers() { return members; }
    public Set<UUID>           getDenied()  { return denied; }
    public Map<String, String> getFlags()   { return flags; }
    public Map<String, double[]> getWarps() { return warps; }

    // ── Spawn personalizado ────────────────────────────────────────────────

    public boolean hasCustomSpawn() { return hasCustomSpawn; }

    public void setCustomSpawn(double x, double y, double z, float yaw, float pitch) {
        spawnX = x; spawnY = y; spawnZ = z;
        spawnYaw = yaw; spawnPitch = pitch;
        hasCustomSpawn = true;
    }

    public double[] getCustomSpawn() {
        return new double[]{spawnX, spawnY, spawnZ, spawnYaw, spawnPitch};
    }

    // ── Warps ─────────────────────────────────────────────────────────────

    public void setWarp(String name, double x, double y, double z, float yaw, float pitch) {
        warps.put(name.toLowerCase(), new double[]{x, y, z, yaw, pitch});
    }

    public boolean removeWarp(String name) {
        return warps.remove(name.toLowerCase()) != null;
    }

    public double[] getWarp(String name) {
        return warps.get(name.toLowerCase());
    }

    // ── Permissões ─────────────────────────────────────────────────────────

    public boolean isOwner(UUID uuid)   { return owner.equals(uuid); }
    public boolean isTrusted(UUID uuid) { return owner.equals(uuid) || members.contains(uuid); }
    public boolean isMember(UUID uuid)  { return members.contains(uuid); }
    public boolean isDenied(UUID uuid)  { return denied.contains(uuid); }

    // ── Flags ──────────────────────────────────────────────────────────────

    public String  getFlag(String flag)              { return flags.get(flag); }
    public boolean getFlagBool(String flag, boolean def) {
        String v = flags.get(flag);
        return v == null ? def : Boolean.parseBoolean(v);
    }

    @Override
    public String toString() {
        return "Plot{owner=" + ownerName + ",grid=(" + gridX + "," + gridZ + "),size=" + currentSize + ",prestige=" + prestigeLevel + "}";
    }
}
