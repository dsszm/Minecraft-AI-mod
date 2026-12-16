package dev.synapseplayer.skills;

import dev.synapseplayer.brain.ActionDirective;
import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.util.math.BlockPos;

/**
 * Translates an LLM-produced {@link ActionDirective} into a validated, deterministic {@link Skill} instance.
 */
public final class SkillFactory {

    private SkillFactory() {
    }

    public static Skill fromDirective(ActionDirective directive, SynapseServerPlayer self) {
        String action = directive.action();
        return switch (action) {
            case "gather", "mine", "chop" -> new GatherBlockSkill(
                    directive.getStringArg("block", directive.getStringArg("target", "log")),
                    directive.getIntArg("count", 4)
            );
            case "craft" -> new CraftItemSkill(
                    directive.getStringArg("item", directive.getStringArg("target", "")),
                    directive.getIntArg("count", 1)
            );
            case "place_block", "place" -> {
                String block = directive.getStringArg("block", directive.getStringArg("item", ""));
                BlockPos targetPos = null;
                if (directive.args().containsKey("x") && directive.args().containsKey("z")) {
                    int x = directive.getIntArg("x", self.getBlockX());
                    int y = directive.getIntArg("y", self.getBlockY());
                    int z = directive.getIntArg("z", self.getBlockZ());
                    targetPos = new BlockPos(x, y, z);
                }
                yield new PlaceBlockSkill(block, targetPos);
            }
            case "build_shelter", "shelter" -> new BuildShelterSkill();
            case "move_to", "goto", "walk" -> {
                int x = directive.getIntArg("x", self.getBlockX());
                int y = directive.getIntArg("y", self.getBlockY());
                int z = directive.getIntArg("z", self.getBlockZ());
                yield new MoveToSkill(new BlockPos(x, y, z));
            }
            case "follow" -> new FollowPlayerSkill(
                    directive.getStringArg("player", directive.getStringArg("target", "")),
                    directive.getDoubleArg("distance", 3.5)
            );
            case "attack", "fight", "hunt" -> new AttackEntitySkill(
                    directive.getStringArg("target", "nearest_hostile")
            );
            case "eat", "heal" -> new EatFoodSkill();
            case "give_item", "give", "drop" -> new GiveItemSkill(
                    directive.getStringArg("player", ""),
                    directive.getStringArg("item", ""),
                    directive.getIntArg("count", 1)
            );
            case "explore", "wander", "scout" -> new ExploreSkill(
                    directive.getStringArg("direction", "random"),
                    directive.getIntArg("distance", 18)
            );
            case "stop" -> null;
            default -> new IdleLookSkill(directive.getIntArg("seconds", 4));
        };
    }
}
