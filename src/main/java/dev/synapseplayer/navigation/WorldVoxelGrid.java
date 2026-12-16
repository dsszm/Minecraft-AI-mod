package dev.synapseplayer.navigation;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * {@link VoxelGrid} adapter backed by a live Minecraft {@link ServerWorld}.
 */
public final class WorldVoxelGrid implements VoxelGrid {
    private final ServerWorld world;
    private final BlockPos.Mutable cursor = new BlockPos.Mutable();

    public WorldVoxelGrid(ServerWorld world) {
        this.world = world;
    }

    @Override
    public boolean isSolidSupport(int x, int y, int z) {
        if (y < world.getBottomY() || y >= world.getTopY()) {
            return false;
        }
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            return false;
        }
        cursor.set(x, y, z);
        BlockState state = world.getBlockState(cursor);
        return !state.getCollisionShape(world, cursor).isEmpty() && !isHazardState(state);
    }

    @Override
    public boolean isPassable(int x, int y, int z) {
        if (y < world.getBottomY() || y >= world.getTopY()) {
            return false;
        }
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            return false;
        }
        cursor.set(x, y, z);
        BlockState state = world.getBlockState(cursor);
        if (state.isAir()) {
            return true;
        }
        if (state.getBlock() instanceof DoorBlock && state.get(DoorBlock.OPEN)) {
            return true;
        }
        if (state.getBlock() instanceof FenceGateBlock && state.get(FenceGateBlock.OPEN)) {
            return true;
        }
        return state.getCollisionShape(world, cursor).isEmpty();
    }

    @Override
    public boolean isHazard(int x, int y, int z) {
        if (y < world.getBottomY()) {
            return true;
        }
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            return true;
        }
        cursor.set(x, y, z);
        return isHazardState(world.getBlockState(cursor));
    }

    @Override
    public boolean isWater(int x, int y, int z) {
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            return false;
        }
        cursor.set(x, y, z);
        FluidState fluid = world.getFluidState(cursor);
        return fluid.isIn(FluidTags.WATER);
    }

    private static boolean isHazardState(BlockState state) {
        if (state.getFluidState().isIn(FluidTags.LAVA)) {
            return true;
        }
        Block block = state.getBlock();
        return block == Blocks.LAVA
                || block == Blocks.FIRE
                || block == Blocks.SOUL_FIRE
                || block == Blocks.CAMPFIRE
                || block == Blocks.SOUL_CAMPFIRE
                || block == Blocks.MAGMA_BLOCK
                || block == Blocks.CACTUS
                || block == Blocks.SWEET_BERRY_BUSH
                || block == Blocks.WITHER_ROSE
                || block == Blocks.POWDER_SNOW;
    }
}
