package dev.synapseplayer.skills;

import dev.synapseplayer.brain.SynapseAgent;

/**
 * Deterministic, multi-tick Minecraft player skill executed on the server tick loop.
 */
public interface Skill {

    /** Short canonical skill identifier (e.g., "gather", "craft", "follow"). */
    String name();

    /** Human-readable status description shown in /ai status and LLM snapshots. */
    String describe();

    /** Advances execution by one server tick (50 ms). */
    SkillStatus tick(SynapseAgent agent);

    /** Summary reported back to the AI brain's episodic memory when the skill finishes or fails. */
    String outcomeMessage();

    /** Cleanup hook called if preempted by survival reflex, user /ai stop, or a new directive. */
    default void onCancel(SynapseAgent agent) {
        agent.getPlayer().getBodyController().resetMining();
        agent.getPlayer().getBodyController().clearMovement();
    }
}
