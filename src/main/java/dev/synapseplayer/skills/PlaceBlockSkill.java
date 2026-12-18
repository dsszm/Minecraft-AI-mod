package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Navigates near a target coordinate (or selects a free adjacent tile) and places a block from inventory.
 */
public final class PlaceBlockSkill implements Skill {
    private final String blockQuery;
    private BlockPos targetPos;
    private final PathNavigator navigator = new PathNavigator();
    private int ticksElapsed = 0;
    private String outcome = "";

    public PlaceBlockSkill(String blockQuery, BlockPos targetPos) {
        this.blockQuery = RecipeCraftingService.normalizeId(blockQuery == null ? "" : blockQuery);
        this.targetPos = targetPos == null ? null : targetPos.immutable();
    }

    @Override
    public String name() {
        return "place_block";
    }

    @Override
    public String describe() {
        return "place_block(" + blockQuery + (targetPos == null ? " nearby" : " at " + targetPos.toShortString()) + ")";
    }

    @Override
    public SkillStatus tick(SynapseAgent agent) {
        ticksElapsed++;
        if (ticksElapsed > 300) {
            outcome = "Timed out placing " + blockQuery + ".";
            return SkillStatus.FAILED;
        }

        SynapseServerPlayer self = agent.getPlayer();
        Item item = RecipeCraftingService.resolveItem(blockQuery);
        if (item == Items.AIR || !(item instanceof BlockItem)) {
            outcome = "'" + blockQuery + "' is not a placeable block item.";
            return SkillStatus.FAILED;
        }
        if (self.getBodyController().findInventorySlot(item) < 0) {
            outcome = "Do not have any " + blockQuery + " in inventory to place.";
            return SkillStatus.FAILED;
        }

        if (targetPos == null) {
            targetPos = self.getBodyController().findNearbyPlaceableSpot(self.blockPosition());
            if (targetPos == null) {
                outcome = "No clear adjacent spot found to place " + blockQuery + ".";
                return SkillStatus.FAILED;
            }
        }

        double distSq = self.blockPosition().distSqr(targetPos);
        if (distSq > 16.0) {
            PathNavigator.StepState state = navigator.navigateTo(
                    self, targetPos, 3.0, false, agent.getConfig().maxPathfindNodes);
            if (state == PathNavigator.StepState.STUCK) {
                outcome = "Cannot reach " + targetPos.toShortString() + " to place " + blockQuery + ".";
                return SkillStatus.FAILED;
            }
            return SkillStatus.RUNNING;
        }

        boolean placed = self.getBodyController().placeBlockFromInventory(targetPos, item);
        if (placed) {
            if (blockQuery.equals("crafting_table") || blockQuery.equals("furnace") || blockQuery.endsWith("_bed")) {
                agent.getMemory().rememberLandmark(blockQuery, targetPos.getX(), targetPos.getY(), targetPos.getZ());
            }
            outcome = "Placed " + blockQuery + " at (" + targetPos.getX() + "," + targetPos.getY() + "," + targetPos.getZ() + ").";
            return SkillStatus.SUCCEEDED;
        }
        outcome = "Failed to place " + blockQuery + " at " + targetPos.toShortString() + " (spot blocked or unsupported).";
        return SkillStatus.FAILED;
    }

    @Override
    public String outcomeMessage() {
        return outcome;
    }
}
