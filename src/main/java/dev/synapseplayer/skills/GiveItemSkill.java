package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * Walks up to a player and drops requested items right in front of them for co-op sharing.
 */
public final class GiveItemSkill implements Skill {
    private final String recipientName;
    private final String itemQuery;
    private final int count;
    private final PathNavigator navigator = new PathNavigator();
    private int ticksElapsed = 0;
    private String outcome = "";

    public GiveItemSkill(String recipientName, String itemQuery, int count) {
        this.recipientName = recipientName == null ? "" : recipientName.trim();
        this.itemQuery = RecipeCraftingService.normalizeId(itemQuery == null ? "" : itemQuery);
        this.count = Math.max(1, Math.min(64, count));
    }

    @Override
    public String name() {
        return "give_item";
    }

    @Override
    public String describe() {
        return "give_item(" + itemQuery + " x" + count + " -> " + recipientName + ")";
    }

    @Override
    public SkillStatus tick(SynapseAgent agent) {
        ticksElapsed++;
        if (ticksElapsed > 360) {
            outcome = "Timed out trying to deliver " + itemQuery + " to " + recipientName + ".";
            return SkillStatus.FAILED;
        }

        SynapseServerPlayer self = agent.getPlayer();
        Item targetItem = RecipeCraftingService.resolveItem(itemQuery);
        if (targetItem == Items.AIR) {
            outcome = "Unknown item '" + itemQuery + "'.";
            return SkillStatus.FAILED;
        }
        if (self.getBodyController().findInventorySlot(targetItem) < 0) {
            outcome = "Do not have any " + itemQuery + " to give.";
            return SkillStatus.FAILED;
        }

        ServerPlayerEntity recipient = findRecipient(self);
        if (recipient == null) {
            outcome = "Recipient player '" + recipientName + "' not found nearby.";
            return SkillStatus.FAILED;
        }

        double distSq = self.squaredDistanceTo(recipient);
        if (distSq > 9.0) {
            PathNavigator.StepState state = navigator.navigateTo(
                    self, recipient.getBlockPos(), 2.5, distSq > 49.0, agent.getConfig().maxPathfindNodes);
            if (state == PathNavigator.StepState.STUCK) {
                outcome = "Could not reach " + recipient.getEntityName() + " to drop items.";
                return SkillStatus.FAILED;
            }
            return SkillStatus.RUNNING;
        }

        self.getBodyController().lookAt(recipient);
        int dropped = dropFromInventory(self, targetItem, count);
        outcome = "Gave " + dropped + "x " + itemQuery + " to " + recipient.getEntityName() + ".";
        return dropped > 0 ? SkillStatus.SUCCEEDED : SkillStatus.FAILED;
    }

    private ServerPlayerEntity findRecipient(SynapseServerPlayer self) {
        ServerPlayerEntity nearestHuman = null;
        double bestDist = Double.MAX_VALUE;
        for (ServerPlayerEntity p : self.getServerWorld().getPlayers()) {
            if (p == self || p.isSpectator()) continue;
            if (!recipientName.isEmpty() && p.getEntityName().equalsIgnoreCase(recipientName)) {
                return p;
            }
            if (!(p instanceof SynapseServerPlayer)) {
                double d = self.squaredDistanceTo(p);
                if (d < bestDist) {
                    bestDist = d;
                    nearestHuman = p;
                }
            }
        }
        return recipientName.isEmpty() ? nearestHuman : null;
    }

    private static int dropFromInventory(SynapseServerPlayer self, Item item, int maxToDrop) {
        PlayerInventory inv = self.getInventory();
        int remaining = maxToDrop;
        int droppedTotal = 0;

        for (int i = 0; i < inv.main.size() && remaining > 0; i++) {
            ItemStack stack = inv.main.get(i);
            if (!stack.isEmpty() && stack.isOf(item)) {
                int take = Math.min(remaining, stack.getCount());
                ItemStack dropStack = stack.split(take);
                self.dropItem(dropStack, false, true);
                remaining -= take;
                droppedTotal += take;
            }
        }
        return droppedTotal;
    }

    @Override
    public String outcomeMessage() {
        return outcome;
    }
}
