package dev.synapseplayer.navigation;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class VoxelPathfinderTest {

    private static final class MockWorldGrid implements VoxelGrid {
        private final Set<GridPos> solids = new HashSet<>();
        private final Set<GridPos> hazards = new HashSet<>();
        private final Set<GridPos> water = new HashSet<>();

        MockWorldGrid flatFloor(int minX, int maxX, int minZ, int maxZ, int floorY) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    solids.add(new GridPos(x, floorY, z));
                }
            }
            return this;
        }

        MockWorldGrid addSolid(int x, int y, int z) {
            solids.add(new GridPos(x, y, z));
            return this;
        }

        MockWorldGrid addHazard(int x, int y, int z) {
            hazards.add(new GridPos(x, y, z));
            return this;
        }

        @Override
        public boolean isSolidSupport(int x, int y, int z) {
            GridPos p = new GridPos(x, y, z);
            return solids.contains(p) && !hazards.contains(p);
        }

        @Override
        public boolean isPassable(int x, int y, int z) {
            return !solids.contains(new GridPos(x, y, z));
        }

        @Override
        public boolean isHazard(int x, int y, int z) {
            return hazards.contains(new GridPos(x, y, z));
        }

        @Override
        public boolean isWater(int x, int y, int z) {
            return water.contains(new GridPos(x, y, z));
        }
    }

    @Test
    void routesAroundSolidWallAndAvoidsLava() {
        MockWorldGrid grid = new MockWorldGrid().flatFloor(-5, 10, -5, 5, 0);
        // Solid 2-tall wall across x=3 from z=-2..2
        for (int z = -2; z <= 2; z++) {
            grid.addSolid(3, 1, z);
            grid.addSolid(3, 2, z);
        }
        // Place lava hazard blocking the north gap (z=-3)
        grid.addHazard(3, 1, -3);

        VoxelPathfinder.PathResult res = VoxelPathfinder.findPath(
                grid, new GridPos(0, 1, 0), new GridPos(6, 1, 0), 0.5, 300
        );

        assertTrue(res.reachedGoal(), "Pathfinder should reach goal by routing around wall & lava");
        assertFalse(res.isEmpty());
        for (GridPos wp : res.waypoints()) {
            assertFalse(grid.isHazard(wp.x(), wp.y(), wp.z()), "Must never step into lava hazard");
            assertTrue(grid.isPassable(wp.x(), wp.y(), wp.z()), "Must never step inside solid wall");
        }
        // Should route around the south gap (z >= 3)
        assertTrue(res.waypoints().stream().anyMatch(p -> p.z() >= 3));
    }

    @Test
    void climbsOneBlockStepAndDropsSafely() {
        MockWorldGrid grid = new MockWorldGrid().flatFloor(0, 8, -2, 2, 0);
        // Raised 1-block ridge at x=3
        for (int z = -2; z <= 2; z++) {
            grid.addSolid(3, 1, z);
        }

        VoxelPathfinder.PathResult res = VoxelPathfinder.findPath(
                grid, new GridPos(0, 1, 0), new GridPos(6, 1, 0), 0.5, 200
        );

        assertTrue(res.reachedGoal());
        assertTrue(res.waypoints().stream().anyMatch(p -> p.x() == 3 && p.y() == 2),
                "Should step up to y=2 on top of the x=3 ridge");
    }

    @Test
    void returnsPartialProgressWhenBudgetCutShort() {
        MockWorldGrid grid = new MockWorldGrid().flatFloor(0, 40, -2, 2, 0);
        VoxelPathfinder.PathResult res = VoxelPathfinder.findPath(
                grid, new GridPos(0, 1, 0), new GridPos(35, 1, 0), 1.0, 20
        );

        assertFalse(res.reachedGoal());
        assertFalse(res.isEmpty(), "Should still return best partial progress path");
        GridPos last = res.waypoints().get(res.waypoints().size() - 1);
        assertTrue(last.x() > 0, "Partial path must move closer toward goal");
    }
}
