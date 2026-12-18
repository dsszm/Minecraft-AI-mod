package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Locale;
import java.util.Random;

/**
 * Picks a safe surface waypoint in a chosen cardinal or random direction and explores there.
 */
public final class ExploreSkill implements Skill {
    private static final Random RANDOM = new Random();

    private final String direction;
    private final int distance;
    private final PathNavigator navigator = new PathNavigator();

    private BlockPos destination = null;
    private int ticksElapsed = 0;
    private String outcome = "";

    public ExploreSkill(String direction, int distance) {
        this.direction = direction == null ? "random" : direction.trim().toLowerCase(Locale.ROOT);
        this.distance = Math.max(8, Math.min(36, distance));
    }

    @Override
    public String name() {
        return "explore";
    }

    @Override
    public String describe() {
        return "explore(" + direction + " " + distance + "m)";
    }

    @Override
    public SkillStatus tick(SynapseAgent agent) {
        ticksElapsed++;
        if (ticksElapsed > 420) {
            outcome = "Finished exploring around (" + agent.getPlayer().getBlockX() + ","
                    + agent.getPlayer().getBlockY() + "," + agent.getPlayer().getBlockZ() + ").";
            return SkillStatus.SUCCEEDED;
        }

        SynapseServerPlayer self = agent.getPlayer();
        if (destination == null) {
            destination = pickDestination(self);
        }

        PathNavigator.StepState state = navigator.navigateTo(
                self,
                destination,
                2.5,
                false,
                agent.getConfig().maxPathfindNodes
        );
        return switch (state) {
            case ARRIVED -> {
                outcome = "Explored to (" + destination.getX() + "," + destination.getY() + "," + destination.getZ() + ").";
                yield SkillStatus.SUCCEEDED;
            }
            case STUCK -> {
                outcome = "Stopped exploration early at (" + self.getBlockX() + "," + self.getBlockY() + "," + self.getBlockZ() + ") due to terrain.";
                yield SkillStatus.SUCCEEDED;
            }
            case MOVING -> SkillStatus.RUNNING;
        };
    }

    private BlockPos pickDestination(SynapseServerPlayer self) {
        double angle;
        switch (direction) {
            case "north", "n" -> angle = -Math.PI / 2.0;
            case "south", "s" -> angle = Math.PI / 2.0;
            case "east", "e" -> angle = 0.0;
            case "west", "w" -> angle = Math.PI;
            default -> angle = RANDOM.nextDouble() * Math.PI * 2.0;
        }
        // Add subtle organic jitter
        angle += (RANDOM.nextDouble() - 0.5) * 0.45;
        int tx = self.getBlockX() + (int) Math.round(Math.cos(angle) * distance);
        int tz = self.getBlockZ() + (int) Math.round(Math.sin(angle) * distance);

        ServerLevel level = self.serverLevel();
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz);
        if (surfaceY <= level.getMinBuildHeight() + 1) {
            surfaceY = self.getBlockY();
        }
        return new BlockPos(tx, surfaceY, tz);
    }

    @Override
    public String outcomeMessage() {
        return outcome;
    }
}
