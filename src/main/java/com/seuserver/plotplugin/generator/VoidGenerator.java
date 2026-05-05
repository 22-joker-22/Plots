package com.seuserver.plotplugin.generator;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.generator.ChunkGenerator;

import java.util.Random;

/**
 * Gerador de mundo void — não gera absolutamente nenhum bloco.
 * Os blocos do plot são colocados manualmente pelo PlotManager.
 */
public class VoidGenerator extends ChunkGenerator {

    @Override
    public ChunkData generateChunkData(World world, Random random, int chunkX, int chunkZ, BiomeGrid biome) {
        // Retorna chunk completamente vazio (só ar)
        return createChunkData(world);
    }

    @Override
    public boolean canSpawn(World world, int x, int z) {
        return true;
    }

    @Override
    public Location getFixedSpawnLocation(World world, Random random) {
        // Spawn no centro da célula (0,0), acima do chão gerado
        return new Location(world, 0.5, 66, 0.5);
    }
}
