package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Locale;

/**
 * Locates matching nearby blocks (logs, ores, stone, dirt, sand, etc.), pathfinds within reach,
 * mines them using realistic tool speed, and waits briefly to collect drops.
 */
public final class GatherBlockSkill implements Skill {
    private final String blockQuery;
    private final int targetCount;
    private final PathNavigator navigator = new PathNavigator();

    private BlockPos currentTarget = null;
    private int minedCount = 0;
    private int pickupWaitTicks = 0;
    private int ticksElapsed = 0;
    private String outcome = "";

    public GatherBlockSkill(String blockQuery, int targetCount) {
        this.blockQuery = RecipeCraftingService.normalizeId(blockQuery == null ? "log" : blockQuery);
        this.targetCount = Math.max(1, Math.min(16, targetCount));
    }

    @Override
    public String name() {
        return "gather";
    }

    @Override
    public String describe() {
        return "gather(" + blockQuery + " " + minedCount + "/" + targetCount + ")";
    }

    @Override
    public SkillStatus tick(SynapseAgent agent) {
        ticksElapsed++;
        if (ticksElapsed > 1200) {
            outcome = "Gathered " + minedCount + "/" + targetCount + " " + blockQuery + " before timing out.";
            return minedCount > 0 ? SkillStatus.SUCCEEDED : SkillStatus.FAILED;
        }

        SynapseServerPlayer self = agent.getPlayer();
        ServerWorld world = self.getServerWorld();

        // Brief pause after breaking a block to step closer & collect dropped items
        if (pickupWaitTicks > 0) {
            pickupWaitTicks--;
            if (currentTarget != null) {
                self.getBodyController().steerToward(Vec3d.ofBottomCenter(currentTarget), false);
            }
            if (pickupWaitTicks == 0) {
                currentTarget = null;
                if (minedCount >= targetCount) {
                    outcome = "Successfully gathered " + minedCount + " " + blockQuery + ".";
                    return SkillStatus.SUCCEEDED;
                }
            }
            return SkillStatus.RUNNING;
        }

        if (currentTarget == null || !matchesBlock(world.getBlockState(currentTarget), agent.getConfig().allowDestructiveActions)) {
            self.getBodyController().resetMining();
            currentTarget = findNearestMatchingBlock(self, agent.getConfig().perceptionBlockRadius + 4,
                    agent.getConfig().allowDestructiveActions);
            navigator.reset();
            if (currentTarget == null) {
                if (minedCount > 0) {
                    outcome = "Gathered " + minedCount + " " + blockQuery + " (no more nearby).";
                    return SkillStatus.SUCCEEDED;
                }
                outcome = "No '" + blockQuery + "' blocks found nearby.";
                return SkillStatus.FAILED;
            }
        }

        double distSq = self.getEyePos().squaredDistanceTo(Vec3d.ofCenter(currentTarget));
        if (distSq <= 18.0) { // ~4.2 blocks reach
            self.getBodyController().clearMovement();
            boolean broken = self.getBodyController().mineBlockTick(currentTarget);
            if (broken) {
                minedCount++;
                pickupWaitTicks = 10;
            }
            return SkillStatus.RUNNING;
        }

        self.getBodyController().resetMining();
        PathNavigator.StepState state = navigator.navigateTo(
                self,
                currentTarget,
                3.2,
                distSq > 49.0,
                agent.getConfig().maxPathfindNodes
        );
        if (state == PathNavigator.StepState.STUCK) {
            outcome = "Cannot reach " + blockQuery + " at " + currentTarget.toShortString()
                    + " (gathered " + minedCount + ").";
            return minedCount > 0 ? SkillStatus.SUCCEEDED : SkillStatus.FAILED;
        }
        return SkillStatus.RUNNING;
    }

    private BlockPos findNearestMatchingBlock(SynapseServerPlayer self, int radius, boolean allowDestructive) {
        ServerWorld world = self.getServerWorld();
        BlockPos origin = self.getBlockPos();
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        BlockPos.Mutable cursor = new BlockPos.Mutable();

        int vRadius = Math.min(8, radius);
        for (int dy = -vRadius; dy <= vRadius; dy++) {
            int y = origin.getY() + dy;
            if (y < world.getBottomY() || y >= world.getTopY()) continue;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    cursor.set(origin.getX() + dx, y, origin.getZ() + dz);
                    BlockState state = world.getBlockState(cursor);
                    if (state.isAir()) continue;
                    if (!matchesBlock(state, allowDestructive)) continue;

                    // Prefer blocks near player's eye height and reachable without tunneling far
                    double distSq = dx * dx + (dy * dy * 1.8) + dz * dz;
                    if (distSq < bestScore) {
                        bestScore = distSq;
                        best = cursor.toImmutable();
                    }
                }
            }
        }
        return best;
    }

    private boolean matchesBlock(BlockState state, boolean allowDestructive) {
        if (state.isAir()) return false;
        Block block = state.getBlock();
        if (!allowDestructive && isProtectedPlayerBlock(state)) {
            return false;
        }
        String path = Registries.BLOCK.getId(block).getPath().toLowerCase(Locale.ROOT);
        if (path.equals(blockQuery)) {
            return true;
        }
        return switch (blockQuery) {
            case "log", "wood", "tree" -> state.isIn(BlockTags.LOGS);
            case "planks" -> state.isIn(BlockTags.PLANKS);
            case "ore" -> path.endsWith("_ore");
            case "coal", "coal_ore" -> path.equals("coal_ore") || path.equals("deepslate_coal_ore");
            case "iron", "iron_ore" -> path.equals("iron_ore") || path.equals("deepslate_iron_ore");
            case "copper", "copper_ore" -> path.equals("copper_ore") || path.equals("deepslate_copper_ore");
            case "gold", "gold_ore" -> path.equals("gold_ore") || path.equals("deepslate_gold_ore");
            case "diamond", "diamond_ore" -> path.equals("diamond_ore") || path.equals("deepslate_diamond_ore");
            case "stone", "cobblestone" -> block == Blocks.STONE || block == Blocks.COBBLESTONE || block == Blocks.DEEPSLATE;
            case "dirt" -> block == Blocks.DIRT || block == Blocks.GRASS_BLOCK;
            case "sand" -> block == Blocks.SAND || block == Blocks.RED_SAND;
            default -> path.contains(blockQuery);
        };
    }

    private static boolean isProtectedPlayerBlock(BlockState state) {
        Block b = state.getBlock();
        return b == Blocks.CHEST
                || b == Blocks.TRAPPED_CHEST
                || b == Blocks.ENDER_CHEST
                || b == Blocks.BARREL
                || b == Blocks.FURNACE
                || b == Blocks.BLAST_FURNACE
                || b == Blocks.SMOKER
                || b == Blocks.SPAWNER
                || b == Blocks.BEACON
                || b == Blocks.ENCHANTING_TABLE
                || state.isIn(BlockTags.BEDS)
                || state.isIn(BlockTags.SHULKER_BOXES);
    }

    @Override
    public String outcomeMessage() {
        return outcome;
    }
}
