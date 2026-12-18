package dev.synapseplayer.brain;

import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Fast-tier survival reflex layer operating at 20 TPS with zero LLM latency.
 * <p>
 * Preempts slower deliberative tasks ONLY when immediate survival is threatened:
 * <ol>
 *   <li>Standing in lava or fire → jump/steer immediately toward a safe dry tile</li>
 *   <li>Submerged underwater with low oxygen → swim straight to the surface</li>
 *   <li>Immediate hostile mob danger (monsters/mobs — never blindly punching human teammates!) → track & defend or retreat at low HP</li>
 *   <li>Low hunger / injured while carrying edible food → eat reflexively</li>
 * </ol>
 */
public final class SurvivalReflexEngine {

    public record ReflexDecision(boolean preempted, String reason) {
        public static final ReflexDecision NONE = new ReflexDecision(false, "");
    }

    private LivingEntity recentHostileAttacker = null;
    private int attackerMemoryTicks = 0;

    // Brief flinch/step-back when accidentally tapped by a human teammate
    private Player recentHumanHitter = null;
    private int humanFlinchTicks = 0;

    public void notifyAttackedBy(Entity attacker) {
        if (attacker instanceof Player human) {
            // Do NOT aggressively attack friendly human players; just look at them & step back briefly
            this.recentHumanHitter = human;
            this.humanFlinchTicks = 20;
            return;
        }
        if (attacker instanceof LivingEntity le && le.isAlive()) {
            this.recentHostileAttacker = le;
            this.attackerMemoryTicks = 120; // Remember hostile mob for 6 seconds
        }
    }

    public ReflexDecision evaluateAndAct(SynapseServerPlayer player) {
        if (attackerMemoryTicks > 0) {
            attackerMemoryTicks--;
            if (attackerMemoryTicks == 0 || recentHostileAttacker == null
                    || !recentHostileAttacker.isAlive() || recentHostileAttacker.isRemoved()) {
                recentHostileAttacker = null;
            }
        }
        if (humanFlinchTicks > 0) {
            humanFlinchTicks--;
            if (recentHumanHitter != null && recentHumanHitter.isAlive()
                    && recentHumanHitter.level() == player.serverLevel()) {
                player.getBodyController().lookAt(recentHumanHitter);
                double distSq = player.distanceToSqr(recentHumanHitter);
                if (distSq < 9.0) {
                    Vec3 away = player.position().subtract(recentHumanHitter.position());
                    double len = Math.max(0.01, Math.sqrt(away.x * away.x + away.z * away.z));
                    player.getBodyController().steerToward(
                            player.position().add((away.x / len) * 2.5, 0, (away.z / len) * 2.5), false);
                }
                if (humanFlinchTicks == 0) {
                    recentHumanHitter = null;
                }
                return new ReflexDecision(true, "Backing away after hit by " + recentHumanHitter.getScoreboardName());
            } else {
                recentHumanHitter = null;
                humanFlinchTicks = 0;
            }
        }

        // 1. Escape lava or fire immediately
        if (player.isInLava() || player.isOnFire()) {
            Vec3 safeEscape = findSafeEscapeDirection(player);
            if (safeEscape != null) {
                player.getBodyController().steerToward(safeEscape, true);
                player.getBodyController().requestJump();
                if (player.isInLava()) {
                    player.getBodyController().requestSwimUp();
                }
                return new ReflexDecision(true, "Escaping lava/fire hazard");
            }
        }

        // 2. Swim upward if drowning
        if (player.isUnderWater() && player.getAirSupply() < player.getMaxAirSupply() * 0.55) {
            player.getBodyController().requestSwimUp();
            player.getBodyController().requestJump();
            return new ReflexDecision(true, "Surfacing for air");
        }

        // 3. Immediate hostile mob defense or low-HP retreat (continuously tracks moving target!)
        LivingEntity imminentThreat = findImminentHostileThreat(player);
        if (imminentThreat != null) {
            double distSq = player.distanceToSqr(imminentThreat);
            if (player.getHealth() <= 6.0f && distSq < 49.0) {
                Vec3 away = player.position().subtract(imminentThreat.position());
                double len = Math.max(0.01, Math.sqrt(away.x * away.x + away.z * away.z));
                Vec3 retreatTarget = player.position().add((away.x / len) * 6.0, 0, (away.z / len) * 6.0);
                player.getBodyController().steerToward(retreatTarget, true);
                if (player.getBodyController().hasEdibleFood() && !player.getBodyController().isEating()) {
                    player.getBodyController().startEatingBestFood();
                }
                return new ReflexDecision(true, "Retreating at low HP from " + imminentThreat.getName().getString());
            }

            // Actively face and engage hostile mobs within 6 blocks
            if (distSq <= 36.0) {
                player.getBodyController().lookAt(imminentThreat);
                if (distSq <= 12.25) {
                    player.getBodyController().attackEntity(imminentThreat);
                }
                if (distSq > 5.0) {
                    player.getBodyController().steerToward(imminentThreat.position(), distSq > 16.0);
                }
                return new ReflexDecision(true, "Fighting " + imminentThreat.getName().getString());
            }
        }

        // 4. Reflex eating when hungry or healing from injury
        boolean needsFood = player.getFoodData().getFoodLevel() <= 12
                || (player.getHealth() < player.getMaxHealth() * 0.7f && player.getFoodData().getFoodLevel() < 18);
        if (needsFood && player.getBodyController().hasEdibleFood()) {
            if (player.getBodyController().startEatingBestFood()) {
                return new ReflexDecision(true, "Reflexively eating food");
            }
        }

        return ReflexDecision.NONE;
    }

    private LivingEntity findImminentHostileThreat(SynapseServerPlayer player) {
        if (recentHostileAttacker != null && recentHostileAttacker.isAlive()
                && !recentHostileAttacker.isRemoved()
                && recentHostileAttacker.level() == player.serverLevel()
                && player.distanceToSqr(recentHostileAttacker) <= 36.0) {
            return recentHostileAttacker;
        }

        AABB dangerBox = player.getBoundingBox().inflate(4.5, 2.5, 4.5);
        List<Monster> hostiles = player.serverLevel().getEntitiesOfClass(
                Monster.class, dangerBox, h -> h.isAlive() && !h.isRemoved()
        );
        Monster closest = null;
        double closestDist = Double.MAX_VALUE;
        for (Monster h : hostiles) {
            double d = player.distanceToSqr(h);
            if (d < closestDist) {
                closestDist = d;
                closest = h;
            }
        }
        return closest;
    }

    private Vec3 findSafeEscapeDirection(SynapseServerPlayer player) {
        BlockPos origin = player.blockPosition();
        var level = player.serverLevel();
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos cand = origin.relative(dir, 2);
            if (level.getFluidState(cand).isEmpty()
                    && level.getBlockState(cand).getCollisionShape(level, cand).isEmpty()
                    && level.getBlockState(cand.above()).getCollisionShape(level, cand.above()).isEmpty()) {
                return Vec3.atBottomCenterOf(cand);
            }
        }
        Vec3 look = player.getViewVector(1.0f);
        return player.position().add(look.x * 3.0, 1.0, look.z * 3.0);
    }
}
