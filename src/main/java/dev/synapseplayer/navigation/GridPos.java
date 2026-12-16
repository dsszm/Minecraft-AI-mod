package dev.synapseplayer.navigation;

/**
 * Lightweight immutable 3D integer coordinate used by the voxel pathfinder
 * so pathfinding logic stays independent of Minecraft world classes and easily unit-testable.
 */
public record GridPos(int x, int y, int z) {

    public GridPos offset(int dx, int dy, int dz) {
        return new GridPos(x + dx, y + dy, z + dz);
    }

    public int manhattanDistance(GridPos other) {
        return Math.abs(x - other.x) + Math.abs(y - other.y) + Math.abs(z - other.z);
    }

    public double euclideanDistance(GridPos other) {
        double dx = x - other.x;
        double dy = y - other.y;
        double dz = z - other.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Override
    public String toString() {
        return "(" + x + ", " + y + ", " + z + ")";
    }
}
