package dev.synapseplayer.navigation;

/**
 * Read-only 3D voxel query interface decoupling A* pathfinding from Minecraft's ServerWorld.
 */
public interface VoxelGrid {

    /** True if a player can stand on top of this block (solid floor support). */
    boolean isSolidSupport(int x, int y, int z);

    /** True if a player's body/head hitbox can occupy this block without colliding. */
    boolean isPassable(int x, int y, int z);

    /** True if entering or standing on this block causes environmental damage (lava, fire, cactus, magma). */
    boolean isHazard(int x, int y, int z);

    /** True if this block contains water where the player can swim. */
    boolean isWater(int x, int y, int z);
}
