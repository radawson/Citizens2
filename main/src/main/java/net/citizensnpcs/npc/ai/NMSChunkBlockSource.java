package net.citizensnpcs.npc.ai;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

import net.citizensnpcs.api.astar.pathfinder.ChunkBlockSource;
import net.citizensnpcs.api.util.BoundingBox;
import net.citizensnpcs.util.NMS;

public class NMSChunkBlockSource extends ChunkBlockSource {
    public NMSChunkBlockSource(Location location, float radius) {
        super(location, radius);
    }

    @Override
    public BlockData getBlockDataAt(int x, int y, int z) {
        if (!isYWithinBounds(y))
            return null;
        if (!NavigationChunkPolicy.isChunkAvailable(world, x >> 4, z >> 4))
            return Material.BEDROCK.createBlockData();
        return super.getBlockDataAt(x, y, z);
    }

    @Override
    protected Chunk getChunkObject(int x, int z) {
        if (!NavigationChunkPolicy.isChunkAvailable(world, x, z))
            return null;
        return super.getChunkObject(x, z);
    }

    @Override
    public BoundingBox getCollisionBox(int x, int y, int z) {
        if (!isYWithinBounds(y))
            return BoundingBox.EMPTY;
        if (!NavigationChunkPolicy.isChunkAvailable(world, x >> 4, z >> 4))
            return BoundingBox.ONE;
        return super.getCollisionBox(x, y, z);
    }

    @Override
    protected BoundingBox getCollisionBox(Chunk chunk, int x, int y, int z) {
        return NMS.getCollisionBox(chunk.getBlock(x, y, z));
    }

    @Override
    public Material getMaterialAt(int x, int y, int z) {
        if (!isYWithinBounds(y))
            return Material.AIR;
        if (!NavigationChunkPolicy.isChunkAvailable(world, x >> 4, z >> 4))
            return Material.BEDROCK;
        return super.getMaterialAt(x, y, z);
    }
}
