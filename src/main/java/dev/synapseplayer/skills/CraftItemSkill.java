package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/**
 * Crafts a requested item using real Minecraft recipes.
 * Automatically navigates to a nearby {@code crafting_table} (or places one from inventory) when a 3x3 recipe is needed.
 */
public final class CraftItemSkill implements Skill {
    private final String itemQuery;
    private final int count;
    private final PathNavigator navigator = new PathNavigator();

    private BlockPos tablePos = null;
    private int ticksElapsed = 0;
    private String outcome = "";

    public CraftItemSkill(String itemQuery, int count) {
        this.itemQuery = RecipeCraftingService.normalizeId(itemQuery == null ? "" : itemQuery);
        this.count = Math.max(1, Math.min(32, count));
    }

    @Override
    public String name() {
        return "craft";
    }

    @Override
    public String describe() {
        return "craft(" + itemQuery + " x" + count + ")";
    }

    @Override
    public SkillStatus tick(SynapseAgent agent) {
        ticksElapsed++;
        if (ticksElapsed > 300) {
            outcome = "Timed out trying to craft " + itemQuery + ".";
            return SkillStatus.FAILED;
        }

        SynapseServerPlayer self = agent.getPlayer();
        boolean needsTable = RecipeCraftingService.requiresCraftingTable(self, itemQuery);

        if (needsTable) {
            if (tablePos == null || !self.serverLevel().getBlockState(tablePos).is(Blocks.CRAFTING_TABLE)) {
                tablePos = findNearestCraftingTable(self, 16);
            }

            // If no table exists nearby, check if we carry one in inventory and place it!
            if (tablePos == null && self.getBodyController().findInventorySlot(Items.CRAFTING_TABLE) >= 0) {
                BlockPos spot = self.getBodyController().findNearbyPlaceableSpot(self.blockPosition());
                if (spot != null && self.getBodyController().placeBlockFromInventory(spot, Items.CRAFTING_TABLE)) {
                    tablePos = spot;
                    agent.getMemory().rememberLandmark("crafting_table", spot.getX(), spot.getY(), spot.getZ());
                }
            }

            if (tablePos == null) {
                outcome = "Need a crafting_table nearby to craft " + itemQuery + " (craft and place a crafting_table first).";
                return SkillStatus.FAILED;
            }

            double distSq = self.blockPosition().distSqr(tablePos);
            if (distSq > 16.0) {
                PathNavigator.StepState state = navigator.navigateTo(
                        self, tablePos, 3.0, false, agent.getConfig().maxPathfindNodes);
                if (state == PathNavigator.StepState.STUCK) {
                    outcome = "Could not reach nearby crafting_table at " + tablePos.toShortString() + ".";
                    return SkillStatus.FAILED;
                }
                return SkillStatus.RUNNING;
            }
            self.getBodyController().lookAt(tablePos);
        }

        RecipeCraftingService.CraftOutcome result = RecipeCraftingService.tryCraft(self, itemQuery, count, tablePos != null);
        outcome = result.message();
        return result.success() ? SkillStatus.SUCCEEDED : SkillStatus.FAILED;
    }

    private static BlockPos findNearestCraftingTable(SynapseServerPlayer self, int radius) {
        ServerLevel level = self.serverLevel();
        BlockPos origin = self.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (level.getBlockState(cursor).is(Blocks.CRAFTING_TABLE)) {
                        double d = dx * dx + dy * dy + dz * dz;
                        if (d < bestDist) {
                            bestDist = d;
                            best = cursor.immutable();
                        }
                    }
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
