package dev.synapseplayer.skills;

import dev.synapseplayer.entity.SynapseServerPlayer;
import dev.synapseplayer.navigation.GridPos;
import dev.synapseplayer.navigation.VoxelPathfinder;
import dev.synapseplayer.navigation.WorldVoxelGrid;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Collections;
import java.util.List;

/**
 * Reusable waypoint follower bridging {@link VoxelPathfinder} with {@link dev.synapseplayer.entity.AiBodyController}.
 * Handles incremental repathing, stuck detection, and smooth steering.
 */
public final class PathNavigator {
    private List<GridPos> waypoints = Collections.emptyList();
    private int index = 0;
    private GridPos lastGoal = null;
    private Vec3d lastProgressPos = null;
    private int stuckTicks = 0;
    private int ticksSincePlan = 999;
    private int repathFailures = 0;

    public enum StepState {
        MOVING,
        ARRIVED,
        STUCK
    }

    public void reset() {
        waypoints = Collections.emptyList();
        index = 0;
        lastGoal = null;
        lastProgressPos = null;
        stuckTicks = 0;
        ticksSincePlan = 999;
        repathFailures = 0;
    }

    /**
     * Drives the AI player one tick closer to {@code goal}.
     */
    public StepState navigateTo(
            SynapseServerPlayer player,
            BlockPos goal,
            double arrivalRadius,
            boolean sprint,
            int maxNodes
    ) {
        Vec3d goalCenter = Vec3d.ofBottomCenter(goal);
        double distSq = player.getPos().squaredDistanceTo(goalCenter);
        if (distSq <= arrivalRadius * arrivalRadius) {
            player.getBodyController().clearMovement();
            return StepState.ARRIVED;
        }

        GridPos goalGrid = new GridPos(goal.getX(), goal.getY(), goal.getZ());
        ticksSincePlan++;

        boolean goalChanged = lastGoal == null || lastGoal.manhattanDistance(goalGrid) >= 2;
        boolean pathExhausted = waypoints.isEmpty() || index >= waypoints.size();

        // Check stuck progress every tick
        if (lastProgressPos == null || player.getPos().squaredDistanceTo(lastProgressPos) > 0.09) {
            lastProgressPos = player.getPos();
            stuckTicks = 0;
        } else {
            stuckTicks++;
        }

        if (goalChanged || pathExhausted || stuckTicks >= 24 || ticksSincePlan >= 50) {
            recomputePath(player, goalGrid, Math.max(1.2, arrivalRadius), maxNodes);
            if (waypoints.isEmpty()) {
                repathFailures++;
                if (repathFailures >= 3) {
                    return StepState.STUCK;
                }
                // Direct fallback nudge if close and clear
                if (distSq < 25.0) {
                    player.getBodyController().steerToward(goalCenter, false);
                    return StepState.MOVING;
                }
                return StepState.STUCK;
            }
            repathFailures = 0;
            stuckTicks = 0;
        }

        // Advance through waypoints already reached
        while (index < waypoints.size()) {
            GridPos wp = waypoints.get(index);
            double dx = (wp.x() + 0.5) - player.getX();
            double dy = wp.y() - player.getY();
            double dz = (wp.z() + 0.5) - player.getZ();
            if (dx * dx + dz * dz < 0.42 && Math.abs(dy) < 1.2) {
                index++;
            } else {
                break;
            }
        }

        if (index >= waypoints.size()) {
            if (player.getPos().squaredDistanceTo(goalCenter) <= (arrivalRadius + 0.75) * (arrivalRadius + 0.75)) {
                return StepState.ARRIVED;
            }
            // Partial path ended — repath next tick toward final goal
            ticksSincePlan = 999;
            return StepState.MOVING;
        }

        GridPos next = waypoints.get(index);
        Vec3d targetVec = new Vec3d(next.x() + 0.5, next.y(), next.z() + 0.5);
        player.getBodyController().steerToward(targetVec, sprint);

        if (next.y() > player.getBlockY() && player.isOnGround()) {
            player.getBodyController().requestJump();
        }
        if (player.isTouchingWater() && next.y() >= player.getBlockY()) {
            player.getBodyController().requestSwimUp();
        }
        return StepState.MOVING;
    }

    private void recomputePath(SynapseServerPlayer player, GridPos goal, double tolerance, int maxNodes) {
        BlockPos feet = player.getBlockPos();
        GridPos start = new GridPos(feet.getX(), feet.getY(), feet.getZ());
        WorldVoxelGrid grid = new WorldVoxelGrid(player.getServerWorld());

        VoxelPathfinder.PathResult result = VoxelPathfinder.findPath(grid, start, goal, tolerance, maxNodes);
        this.waypoints = result.waypoints();
        this.index = waypoints.size() > 1 ? 1 : 0;
        this.lastGoal = goal;
        this.ticksSincePlan = 0;
    }
}
