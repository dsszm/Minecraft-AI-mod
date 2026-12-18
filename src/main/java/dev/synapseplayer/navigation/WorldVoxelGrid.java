package dev.synapseplayer.navigation;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * {@link VoxelGrid} adapter backed by a live Minecraft {@link ServerLevel}.
 */
public final class WorldVoxelGrid implements VoxelGrid {
    private final ServerLevel level;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    public WorldVoxelGrid(ServerLevel level) {
        this.level = level;
    }

    @Override
    public boolean isSolidSupport(int x, int y, int z) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) {
            return false;
        }
        if (!level.hasChunk(x >> 4, z >> 4)) {
            return false;
        }
        cursor.set(x, y, z);
        BlockState state = level.getBlockState(cursor);
        return !state.getCollisionShape(level, cursor).isEmpty() && !isHazardState(state);
    }

    @Override
    public boolean isPassable(int x, int y, int z) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) {
            return false;
        }
        if (!level.hasChunk(x >> 4, z >> 4)) {
            return false;
        }
        cursor.set(x, y, z);
        BlockState state = level.getBlockState(cursor);
        if (state.isAir()) {
            return true;
        }
        if (state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.OPEN)) {
            return true;
        }
        if (state.getBlock() instanceof FenceGateBlock && state.getValue(FenceGateBlock.OPEN)) {
            return true;
        }
        return state.getCollisionShape(level, cursor).isEmpty();
    }

    @Override
    public boolean isHazard(int x, int y, int z) {
        if (y < level.getMinBuildHeight()) {
            return true;
        }
        if (!level.hasChunk(x >> 4, z >> 4)) {
            return true;
        }
        cursor.set(x, y, z);
        return isHazardState(level.getBlockState(cursor));
    }

    @Override
    public boolean isWater(int x, int y, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) {
            return false;
        }
        cursor.set(x, y, z);
        FluidState fluid = level.getFluidState(cursor);
        return fluid.is(FluidTags.WATER);
    }

    private static boolean isHazardState(BlockState state) {
        if (state.getFluidState().is(FluidTags.LAVA)) {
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
