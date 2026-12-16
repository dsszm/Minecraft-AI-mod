package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.entity.player.PlayerEntity;

/**
 * Waits calmly for a short duration while looking naturally toward nearby players.
 */
public final class IdleLookSkill implements Skill {
    private final int durationTicks;
    private int ticksElapsed = 0;

    public IdleLookSkill(int seconds) {
        this.durationTicks = Math.max(20, Math.min(200, seconds * 20));
    }

    @Override
    public String name() {
        return "idle";
    }

    @Override
    public String describe() {
        return "idle(" + ((durationTicks - ticksElapsed) / 20) + "s left)";
    }

    @Override
    public SkillStatus tick(SynapseAgent agent) {
        ticksElapsed++;
        SynapseServerPlayer self = agent.getPlayer();
        self.getBodyController().clearMovement();

        if (ticksElapsed % 15 == 1) {
            PlayerEntity nearest = self.getServerWorld().getClosestPlayer(self, 10.0);
            if (nearest != null) {
                self.getBodyController().lookAt(nearest);
            }
        }
        return ticksElapsed >= durationTicks ? SkillStatus.SUCCEEDED : SkillStatus.RUNNING;
    }

    @Override
    public String outcomeMessage() {
        return "Observed surroundings briefly.";
    }
}
