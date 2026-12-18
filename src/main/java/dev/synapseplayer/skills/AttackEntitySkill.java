package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Locale;

/**
 * Tracks and engages a specified mob type or nearest hostile entity in melee combat.
 */
public final class AttackEntitySkill implements Skill {
    private final String targetQuery;
    private final PathNavigator navigator = new PathNavigator();
    private LivingEntity lockedTarget = null;
    private int ticksElapsed = 0;
    private String outcome = "";

    public AttackEntitySkill(String targetQuery) {
        this.targetQuery = (targetQuery == null || targetQuery.isBlank())
                ? "nearest_hostile"
                : RecipeCraftingService.normalizeId(targetQuery);
    }

    @Override
    public String name() {
        return "attack";
    }

    @Override
    public String describe() {
        return "attack(" + targetQuery + ")";
    }

    @Override
    public SkillStatus tick(SynapseAgent agent) {
        ticksElapsed++;
        if (ticksElapsed > 320) {
            outcome = "Combat pursuit timed out for '" + targetQuery + "'.";
            return SkillStatus.FAILED;
        }

        SynapseServerPlayer self = agent.getPlayer();
        if (lockedTarget == null || !lockedTarget.isAlive() || lockedTarget.isRemoved()
                || lockedTarget.level() != self.serverLevel()) {
            if (lockedTarget != null && !lockedTarget.isAlive()) {
                outcome = "Defeated " + lockedTarget.getName().getString() + ".";
                return SkillStatus.SUCCEEDED;
            }
            lockedTarget = findTarget(self);
            if (lockedTarget == null) {
                outcome = "No matching target '" + targetQuery + "' found nearby.";
                return SkillStatus.FAILED;
            }
        }

        double distSq = self.distanceToSqr(lockedTarget);
        if (distSq <= 11.5) {
            self.getBodyController().attackEntity(lockedTarget);
            // Keep facing & gentle spacing
            if (distSq > 5.0) {
                self.getBodyController().steerToward(lockedTarget.position(), false);
            } else {
                self.getBodyController().clearMovement();
            }
            if (!lockedTarget.isAlive()) {
                outcome = "Defeated " + lockedTarget.getName().getString() + ".";
                return SkillStatus.SUCCEEDED;
            }
            return SkillStatus.RUNNING;
        }

        PathNavigator.StepState step = navigator.navigateTo(
                self,
                lockedTarget.blockPosition(),
                2.6,
                true,
                agent.getConfig().maxPathfindNodes
        );
        if (step == PathNavigator.StepState.STUCK) {
            outcome = "Cannot reach " + lockedTarget.getName().getString() + ".";
            return SkillStatus.FAILED;
        }
        return SkillStatus.RUNNING;
    }

    private LivingEntity findTarget(SynapseServerPlayer self) {
        AABB box = self.getBoundingBox().inflate(24, 10, 24);
        List<Entity> candidates = self.serverLevel().getEntities(
                self, box, e -> e instanceof LivingEntity le && le.isAlive() && !le.isSpectator()
        );

        LivingEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (Entity e : candidates) {
            LivingEntity le = (LivingEntity) e;
            // Never attack human players unless explicitly named (and protect fellow AI players by default)
            if (le instanceof Player && !le.getScoreboardName().equalsIgnoreCase(targetQuery)) {
                continue;
            }
            if (!matchesTarget(le)) {
                continue;
            }
            double d = self.distanceToSqr(le);
            if (d < bestDistSq) {
                bestDistSq = d;
                best = le;
            }
        }
        return best;
    }

    private boolean matchesTarget(LivingEntity entity) {
        if (targetQuery.equals("nearest_hostile") || targetQuery.equals("hostile") || targetQuery.equals("monster")) {
            return entity instanceof Monster;
        }
        String typePath = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath().toLowerCase(Locale.ROOT);
        return typePath.equals(targetQuery)
                || typePath.contains(targetQuery)
                || entity.getScoreboardName().equalsIgnoreCase(targetQuery);
    }

    @Override
    public String outcomeMessage() {
        return outcome;
    }
}
