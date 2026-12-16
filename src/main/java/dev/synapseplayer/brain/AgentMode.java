package dev.synapseplayer.brain;

import java.util.Locale;

/**
 * Operating mode controlling how proactively an AI player takes initiative.
 */
public enum AgentMode {
    /** Proactively survives, gathers, crafts, builds shelter at night, and collaborates with players. */
    AUTONOMOUS("autonomous"),

    /** Prioritizes player requests and accompanies nearby players, taking light self-care actions. */
    ASSISTANT("assistant"),

    /** Remains passive until spoken to or commanded, only performing life-saving reflexes. */
    PASSIVE("passive");

    private final String id;

    AgentMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static AgentMode fromString(String raw) {
        if (raw == null) {
            return AUTONOMOUS;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "assistant", "assist", "helper" -> ASSISTANT;
            case "passive", "standby", "idle" -> PASSIVE;
            default -> AUTONOMOUS;
        };
    }
}
