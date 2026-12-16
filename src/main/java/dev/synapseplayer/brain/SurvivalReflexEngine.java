package dev.synapseplayer.brain;

import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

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
    private PlayerEntity recentHumanHitter = null;
    private int humanFlinchTicks = 0;

    public void notifyAttackedBy(Entity attacker) {
        if (attacker instanceof PlayerEntity human) {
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
                    && recentHumanHitter.getWorld() == player.getServerWorld()) {
                player.getBodyController().lookAt(recentHumanHitter);
                double distSq = player.squaredDistanceTo(recentHumanHitter);
                if (distSq < 9.0) {
                    Vec3d away = player.getPos().subtract(recentHumanHitter.getPos());
                    double len = Math.max(0.01, Math.sqrt(away.x * away.x + away.z * away.z));
                    player.getBodyController().steerToward(
                            player.getPos().add((away.x / len) * 2.5, 0, (away.z / len) * 2.5), false);
                }
                if (humanFlinchTicks == 0) {
                    recentHumanHitter = null;
                }
                return new ReflexDecision(true, "Backing away after hit by " + recentHumanHitter.getEntityName());
            } else {
                recentHumanHitter = null;
                humanFlinchTicks = 0;
            }
        }

        // 1. Escape lava or fire immediately
        if (player.isInLava() || player.isOnFire()) {
            Vec3d safeEscape = findSafeEscapeDirection(player);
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
        if (player.isSubmergedInWater() && player.getAir() < player.getMaxAir() * 0.55) {
            player.getBodyController().requestSwimUp();
            player.getBodyController().requestJump();
            return new ReflexDecision(true, "Surfacing for air");
        }

        // 3. Immediate hostile mob defense or low-HP retreat (continuously tracks moving target!)
        LivingEntity imminentThreat = findImminentHostileThreat(player);
        if (imminentThreat != null) {
            double distSq = player.squaredDistanceTo(imminentThreat);
            if (player.getHealth() <= 6.0f && distSq < 49.0) {
                Vec3d away = player.getPos().subtract(imminentThreat.getPos());
                double len = Math.max(0.01, Math.sqrt(away.x * away.x + away.z * away.z));
                Vec3d retreatTarget = player.getPos().add((away.x / len) * 6.0, 0, (away.z / len) * 6.0);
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
                    player.getBodyController().steerToward(imminentThreat.getPos(), distSq > 16.0);
                }
                return new ReflexDecision(true, "Fighting " + imminentThreat.getName().getString());
            }
        }

        // 4. Reflex eating when hungry or healing from injury
        boolean needsFood = player.getHungerManager().getFoodLevel() <= 12
                || (player.getHealth() < player.getMaxHealth() * 0.7f && player.getHungerManager().getFoodLevel() < 18);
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
                && recentHostileAttacker.getWorld() == player.getServerWorld()
                && player.squaredDistanceTo(recentHostileAttacker) <= 36.0) {
            return recentHostileAttacker;
        }

        Box dangerBox = player.getBoundingBox().expand(4.5, 2.5, 4.5);
        List<HostileEntity> hostiles = player.getServerWorld().getEntitiesByClass(
                HostileEntity.class, dangerBox, h -> h.isAlive() && !h.isRemoved()
        );
        HostileEntity closest = null;
        double closestDist = Double.MAX_VALUE;
        for (HostileEntity h : hostiles) {
            double d = player.squaredDistanceTo(h);
            if (d < closestDist) {
                closestDist = d;
                closest = h;
            }
        }
        return closest;
    }

    private Vec3d findSafeEscapeDirection(SynapseServerPlayer player) {
        BlockPos origin = player.getBlockPos();
        var world = player.getServerWorld();
        for (Direction dir : Direction.Type.HORIZONTAL) {
            BlockPos cand = origin.offset(dir, 2);
            if (world.getFluidState(cand).isEmpty()
                    && world.getBlockState(cand).getCollisionShape(world, cand).isEmpty()
                    && world.getBlockState(cand.up()).getCollisionShape(world, cand.up()).isEmpty()) {
                return Vec3d.ofBottomCenter(cand);
            }
        }
        Vec3d look = player.getRotationVec(1.0f);
        return player.getPos().add(look.x * 3.0, 1.0, look.z * 3.0);
    }
}
