package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * Follows a specified player (or the nearest human player if unspecified) at a comfortable distance.
 */
public final class FollowPlayerSkill implements Skill {
    private final String targetPlayerName;
    private final double desiredDistance;
    private final PathNavigator navigator = new PathNavigator();
    private int ticksElapsed = 0;
    private String outcome = "";

    public FollowPlayerSkill(String targetPlayerName, double desiredDistance) {
        this.targetPlayerName = targetPlayerName == null ? "" : targetPlayerName.trim();
        this.desiredDistance = Math.max(2.0, Math.min(10.0, desiredDistance));
    }

    @Override
    public String name() {
        return "follow";
    }

    @Override
    public String describe() {
        return "follow(" + (targetPlayerName.isEmpty() ? "nearest" : targetPlayerName) + ")";
    }

    @Override
    public SkillStatus tick(SynapseAgent agent) {
        ticksElapsed++;
        SynapseServerPlayer self = agent.getPlayer();
        ServerPlayerEntity target = resolveTargetPlayer(self);
        if (target == null) {
            outcome = "Could not find player '" + targetPlayerName + "' in the same dimension.";
            return SkillStatus.FAILED;
        }

        double dist = Math.sqrt(self.squaredDistanceTo(target));
        if (dist <= desiredDistance) {
            self.getBodyController().clearMovement();
            self.getBodyController().lookAt(target);
            // Complete gracefully after staying with the player for a while so the AI can re-evaluate
            if (ticksElapsed >= 160) {
                outcome = "Accompanied " + target.getEntityName() + " closely.";
                return SkillStatus.SUCCEEDED;
            }
            return SkillStatus.RUNNING;
        }

        boolean sprint = dist > desiredDistance + 4.0;
        PathNavigator.StepState state = navigator.navigateTo(
                self,
                target.getBlockPos(),
                desiredDistance,
                sprint,
                agent.getConfig().maxPathfindNodes
        );
        if (state == PathNavigator.StepState.STUCK) {
            outcome = "Lost path while trying to follow " + target.getEntityName() + ".";
            return SkillStatus.FAILED;
        }
        return SkillStatus.RUNNING;
    }

    private ServerPlayerEntity resolveTargetPlayer(SynapseServerPlayer self) {
        ServerPlayerEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (ServerPlayerEntity p : self.getServerWorld().getPlayers()) {
            if (p == self || p.isSpectator()) continue;
            if (!targetPlayerName.isEmpty()) {
                if (p.getEntityName().equalsIgnoreCase(targetPlayerName)) {
                    return p;
                }
            } else {
                // Skip other AI players when looking for nearest human
                if (p instanceof SynapseServerPlayer) continue;
                double d = self.squaredDistanceTo(p);
                if (d < bestDistSq) {
                    bestDistSq = d;
                    best = p;
                }
            }
        }
        return best;
    }

    @Override
    public String outcomeMessage() {
        return outcome;
    }
}
