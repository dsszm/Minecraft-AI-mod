package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.entity.SynapseServerPlayer;

/**
 * Eats the best available edible food from the AI player's inventory.
 */
public final class EatFoodSkill implements Skill {
    private boolean started = false;
    private String outcome = "";

    @Override
    public String name() {
        return "eat";
    }

    @Override
    public String describe() {
        return "eat(food)";
    }

    @Override
    public SkillStatus tick(SynapseAgent agent) {
        SynapseServerPlayer self = agent.getPlayer();
        if (!started) {
            if (self.getHungerManager().getFoodLevel() >= 20 && self.getHealth() >= self.getMaxHealth()) {
                outcome = "Already full hunger and health.";
                return SkillStatus.SUCCEEDED;
            }
            if (!self.getBodyController().startEatingBestFood()) {
                outcome = "No edible food available in inventory.";
                return SkillStatus.FAILED;
            }
            started = true;
            return SkillStatus.RUNNING;
        }

        if (self.getBodyController().isEating()) {
            return SkillStatus.RUNNING;
        }
        outcome = "Ate food (food=" + self.getHungerManager().getFoodLevel() + "/20, hp="
                + String.format("%.1f", self.getHealth()) + ").";
        return SkillStatus.SUCCEEDED;
    }

    @Override
    public String outcomeMessage() {
        return outcome;
    }
}
