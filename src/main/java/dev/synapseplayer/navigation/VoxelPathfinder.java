package dev.synapseplayer.navigation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Bounded 3D A* pathfinder tailored for a 2-block-tall Minecraft player.
 * <p>
 * Supports:
 * <ul>
 *   <li>Cardinal and corner-safe diagonal walking</li>
 *   <li>1-block step-up jumps (verifying overhead clearance)</li>
 *   <li>1 to 3 block safe drop-downs</li>
 *   <li>Swimming across water (with a slight traversal penalty)</li>
 *   <li>Strict hazard avoidance (lava, fire, cactus, magma)</li>
 *   <li>Graceful partial-path fallback when target exceeds node expansion budget</li>
 * </ul>
 */
public final class VoxelPathfinder {

    public record PathResult(List<GridPos> waypoints, boolean reachedGoal, int expandedNodes) {
        public boolean isEmpty() {
            return waypoints.isEmpty();
        }
    }

    private static final int MAX_SAFE_DROP = 3;

    // 4 cardinal directions + 4 diagonal directions
    private static final int[][] HORIZONTAL_DIRS = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    private VoxelPathfinder() {
    }

    /**
     * Finds a walkable 3D path from {@code start} to within {@code goalTolerance} blocks of {@code goal}.
     */
    public static PathResult findPath(
            VoxelGrid grid,
            GridPos start,
            GridPos goal,
            double goalTolerance,
            int maxExpandedNodes
    ) {
        if (start.euclideanDistance(goal) <= goalTolerance) {
            return new PathResult(List.of(start), true, 0);
        }

        PriorityQueue<Node> openSet = new PriorityQueue<>(Comparator.comparingDouble(n -> n.fScore));
        Map<GridPos, Node> allNodes = new HashMap<>();
        Set<GridPos> closedSet = new HashSet<>();

        Node startNode = new Node(start, null, 0.0, heuristic(start, goal));
        openSet.add(startNode);
        allNodes.put(start, startNode);

        Node bestClosest = startNode;
        double bestClosestDist = start.euclideanDistance(goal);
        int expanded = 0;

        while (!openSet.isEmpty() && expanded < maxExpandedNodes) {
            Node current = openSet.poll();
            if (!closedSet.add(current.pos)) {
                continue;
            }
            expanded++;

            double distToGoal = current.pos.euclideanDistance(goal);
            if (distToGoal < bestClosestDist) {
                bestClosestDist = distToGoal;
                bestClosest = current;
            }
            if (distToGoal <= goalTolerance) {
                return new PathResult(reconstructPath(current), true, expanded);
            }

            for (NeighborStep step : enumerateNeighbors(grid, current.pos)) {
                if (closedSet.contains(step.pos)) {
                    continue;
                }
                double tentativeG = current.gScore + step.cost;
                Node existing = allNodes.get(step.pos);
                if (existing == null || tentativeG < existing.gScore) {
                    double f = tentativeG + heuristic(step.pos, goal);
                    Node next = new Node(step.pos, current, tentativeG, f);
                    allNodes.put(step.pos, next);
                    openSet.add(next);
                }
            }
        }

        // Budget exhausted or unreachable: return best progress path if we moved closer
        if (bestClosest != startNode) {
            return new PathResult(reconstructPath(bestClosest), false, expanded);
        }
        return new PathResult(Collections.emptyList(), false, expanded);
    }

    private static List<NeighborStep> enumerateNeighbors(VoxelGrid grid, GridPos pos) {
        List<NeighborStep> neighbors = new ArrayList<>(12);
        boolean inWaterNow = grid.isWater(pos.x(), pos.y(), pos.z());

        // Vertical swim-up / swim-down when already in water
        if (inWaterNow) {
            GridPos up = pos.offset(0, 1, 0);
            if (canOccupyBody(grid, up)) {
                neighbors.add(new NeighborStep(up, 1.4));
            }
            GridPos down = pos.offset(0, -1, 0);
            if (canOccupyBody(grid, down) && !grid.isHazard(down.x(), down.y() - 1, down.z())) {
                neighbors.add(new NeighborStep(down, 1.3));
            }
        }

        for (int[] dir : HORIZONTAL_DIRS) {
            int dx = dir[0];
            int dz = dir[1];
            boolean isDiagonal = dx != 0 && dz != 0;

            int nx = pos.x() + dx;
            int nz = pos.z() + dz;

            // Prevent squeezing diagonally between two solid corners
            if (isDiagonal) {
                if (!canOccupyBody(grid, new GridPos(pos.x() + dx, pos.y(), pos.z()))
                        || !canOccupyBody(grid, new GridPos(pos.x(), pos.y(), pos.z() + dz))) {
                    continue;
                }
            }

            double baseCost = isDiagonal ? 1.414 : 1.0;

            // 1. Flat step (or swimming horizontally)
            GridPos flat = new GridPos(nx, pos.y(), nz);
            if (canStandOrSwimAt(grid, flat)) {
                double cost = baseCost + (grid.isWater(nx, pos.y(), nz) ? 0.8 : 0.0);
                neighbors.add(new NeighborStep(flat, cost));
                continue;
            }

            // 2. Step-up (+1 Y) - check head clearance above current position too!
            if (!isDiagonal) {
                GridPos stepUp = new GridPos(nx, pos.y() + 1, nz);
                boolean headroomAtStart = grid.isPassable(pos.x(), pos.y() + 2, pos.z())
                        && !grid.isHazard(pos.x(), pos.y() + 2, pos.z());
                if (headroomAtStart && canStandOrSwimAt(grid, stepUp)) {
                    double cost = baseCost + 0.6 + (grid.isWater(nx, pos.y() + 1, nz) ? 0.6 : 0.0);
                    neighbors.add(new NeighborStep(stepUp, cost));
                    continue;
                }
            }

            // 3. Safe drop-down (-1 to -MAX_SAFE_DROP Y)
            if (canOccupyBody(grid, flat)) {
                for (int drop = 1; drop <= MAX_SAFE_DROP; drop++) {
                    int ny = pos.y() - drop;
                    GridPos landing = new GridPos(nx, ny, nz);
                    if (!grid.isPassable(nx, ny, nz) || grid.isHazard(nx, ny, nz)) {
                        break; // Hit obstacle or hazard while falling
                    }
                    if (canStandOrSwimAt(grid, landing)) {
                        double cost = baseCost + (drop * 0.35) + (grid.isWater(nx, ny, nz) ? 0.5 : 0.0);
                        neighbors.add(new NeighborStep(landing, cost));
                        break;
                    }
                }
            }
        }

        return neighbors;
    }

    /** Checks that the 2-block-tall player body fits without colliding or touching hazards. */
    private static boolean canOccupyBody(VoxelGrid grid, GridPos feet) {
        int x = feet.x();
        int y = feet.y();
        int z = feet.z();
        return grid.isPassable(x, y, z)
                && grid.isPassable(x, y + 1, z)
                && !grid.isHazard(x, y, z)
                && !grid.isHazard(x, y + 1, z);
    }

    /** True if player can stand solidly here OR buoyantly swim here without hitting hazards. */
    private static boolean canStandOrSwimAt(VoxelGrid grid, GridPos feet) {
        if (!canOccupyBody(grid, feet)) {
            return false;
        }
        int x = feet.x();
        int y = feet.y();
        int z = feet.z();
        if (grid.isHazard(x, y - 1, z)) {
            return false;
        }
        return grid.isSolidSupport(x, y - 1, z) || grid.isWater(x, y, z) || grid.isWater(x, y - 1, z);
    }

    private static double heuristic(GridPos a, GridPos b) {
        double dx = Math.abs(a.x() - b.x());
        double dy = Math.abs(a.y() - b.y());
        double dz = Math.abs(a.z() - b.z());
        // Octile horizontal distance + weighted vertical cost
        double minHoriz = Math.min(dx, dz);
        double maxHoriz = Math.max(dx, dz);
        return (maxHoriz - minHoriz) + minHoriz * 1.414 + dy * 1.3;
    }

    private static List<GridPos> reconstructPath(Node end) {
        List<GridPos> path = new ArrayList<>();
        Node cur = end;
        while (cur != null) {
            path.add(cur.pos);
            cur = cur.parent;
        }
        Collections.reverse(path);
        return path;
    }

    private record NeighborStep(GridPos pos, double cost) {
    }

    private static final class Node {
        final GridPos pos;
        final Node parent;
        final double gScore;
        final double fScore;

        Node(GridPos pos, Node parent, double gScore, double fScore) {
            this.pos = pos;
            this.parent = parent;
            this.gScore = gScore;
            this.fScore = fScore;
        }
    }
}
