package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * Constructs a compact 5x5x3 starter survival shelter around the AI player's initial position
 * using available building blocks (cobblestone, planks, dirt, logs) and places a torch inside if carried.
 */
public final class BuildShelterSkill implements Skill {
    private final List<BlockPos> blueprint = new ArrayList<>();
    private BlockPos center = null;
    private int cursorIndex = 0;
    private int placedCount = 0;
    private int tickDelay = 0;
    private String outcome = "";

    @Override
    public String name() {
        return "build_shelter";
    }

    @Override
    public String describe() {
        return "build_shelter(" + placedCount + " blocks placed)";
    }

    @Override
    public SkillStatus tick(SynapseAgent agent) {
        SynapseServerPlayer self = agent.getPlayer();
        if (center == null) {
            center = self.blockPosition().immutable();
            generateBlueprint(center);
        }

        if (tickDelay > 0) {
            tickDelay--;
            return SkillStatus.RUNNING;
        }

        while (cursorIndex < blueprint.size()) {
            BlockPos pos = blueprint.get(cursorIndex++);
            if (!self.serverLevel().getBlockState(pos).canBeReplaced()) {
                continue;
            }
            Item material = pickBuildingMaterial(self);
            if (material == null) {
                outcome = placedCount > 0
                        ? "Built partial shelter (" + placedCount + " blocks); ran out of building blocks."
                        : "No building blocks (cobblestone/planks/dirt) available in inventory to build a shelter.";
                return placedCount >= 12 ? SkillStatus.SUCCEEDED : SkillStatus.FAILED;
            }
            if (self.getBodyController().placeBlockFromInventory(pos, material)) {
                placedCount++;
                tickDelay = 3; // Realistic human-like placement cadence
                return SkillStatus.RUNNING;
            }
        }

        // Place an interior torch if available
        if (self.getBodyController().findInventorySlot(Items.TORCH) >= 0) {
            BlockPos torchSpot = center.east();
            if (self.serverLevel().getBlockState(torchSpot).canBeReplaced()) {
                self.getBodyController().placeBlockFromInventory(torchSpot, Items.TORCH);
            }
        }

        agent.getMemory().rememberLandmark("shelter", center.getX(), center.getY(), center.getZ());
        outcome = "Finished building starter shelter (" + placedCount + " blocks) at ("
                + center.getX() + "," + center.getY() + "," + center.getZ() + ").";
        return SkillStatus.SUCCEEDED;
    }

    private void generateBlueprint(BlockPos origin) {
        // 5x5 walls (radius 2, height 3) leaving a 1x2 doorway on the south side (+Z)
        for (int y = 0; y < 3; y++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean isWall = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                    if (!isWall) continue;
                    // Leave doorway on south center at y=0 and y=1
                    if (dz == 2 && dx == 0 && y < 2) continue;
                    blueprint.add(origin.offset(dx, y, dz));
                }
            }
        }
        // 5x5 flat roof at y=3
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                blueprint.add(origin.offset(dx, 3, dz));
            }
        }
    }

    private static Item pickBuildingMaterial(SynapseServerPlayer self) {
        Inventory inv = self.getInventory();
        Item fallback = null;
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack stack = inv.items.get(i);
            if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem)) continue;
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            if (id.equals("cobblestone") || id.endsWith("_planks") || id.equals("stone_bricks") || id.equals("cobbled_deepslate")) {
                return stack.getItem();
            }
            if (fallback == null && (id.equals("dirt") || id.equals("netherrack") || id.endsWith("_log"))) {
                fallback = stack.getItem();
            }
        }
        return fallback;
    }

    @Override
    public String outcomeMessage() {
        return outcome;
    }
}
