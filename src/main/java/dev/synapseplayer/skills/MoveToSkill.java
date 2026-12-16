package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;
import net.minecraft.util.math.BlockPos;

/**
 * Navigates the AI player to a target 3D coordinate using {@link PathNavigator}.
 */
public final class MoveToSkill implements Skill {
    private final BlockPos target;
    private final PathNavigator navigator = new PathNavigator();
    private int ticksElapsed = 0;
    private String outcome = "";

    public MoveToSkill(BlockPos target) {
        this.target = target.toImmutable();
    }

    @Override
    public String name() {
        return "move_to";
    }

    @Override
    public String describe() {
        return "move_to(" + target.getX() + "," + target.getY() + "," + target.getZ() + ")";
    }

    @Override
    public SkillStatus tick(SynapseAgent agent) {
        ticksElapsed++;
        if (ticksElapsed > 500) {
            outcome = "Timed out moving to " + target.toShortString() + ".";
            return SkillStatus.FAILED;
        }

        double distSq = agent.getPlayer().getPos().squaredDistanceTo(
                target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
        boolean sprint = distSq > 36.0;

        PathNavigator.StepState state = navigator.navigateTo(
                agent.getPlayer(),
                target,
                1.8,
                sprint,
                agent.getConfig().maxPathfindNodes
        );
        return switch (state) {
            case ARRIVED -> {
                outcome = "Arrived at (" + target.getX() + "," + target.getY() + "," + target.getZ() + ").";
                yield SkillStatus.SUCCEEDED;
            }
            case STUCK -> {
                outcome = "Could not find a safe path to (" + target.getX() + "," + target.getY() + "," + target.getZ() + ").";
                yield SkillStatus.FAILED;
            }
            case MOVING -> SkillStatus.RUNNING;
        };
    }

    @Override
    public String outcomeMessage() {
        return outcome;
    }
}
