package dev.synapseplayer.brain;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.synapseplayer.config.ModConfig;
import dev.synapseplayer.perception.SensorySnapshot;

import java.util.List;

/**
 * Constructs system prompts, user sensory prompts, and OpenAI-compatible request JSON payloads.
 */
public final class PromptBuilder {

    private PromptBuilder() {
    }

    public static String buildSystemPrompt(String agentName, String persona, AgentMode mode, ModConfig config) {
        boolean isChinese = config.language != null && config.language.toLowerCase().startsWith("zh");
        StringBuilder sb = new StringBuilder(1200);
        sb.append("You are ").append(agentName)
                .append(", a real player living inside a Minecraft 1.20.1 world.\n");
        sb.append("Persona: ").append(persona).append('\n');
        sb.append("Mode: ").append(mode.id()).append('\n');
        sb.append("Language for `say`: ").append(isChinese ? "Simplified Chinese (简体中文, 自然简短)" : config.language).append('\n');

        sb.append("""

                CRITICAL OUTPUT RULES:
                - Always respond with ONE JSON object (or call `execute_action`) containing:
                  {"thought": "brief internal reasoning", "say": "optional short chat message or empty string", "action": "<skill_name>", "args": { ... }}
                - Keep `say` empty ("") when doing silent autonomous tasks; speak concisely (< 60 chars) when replying to players or reporting key milestones.
                - Only use exact Minecraft item/block/entity identifiers in lowercase snake_case (e.g. oak_log, cobblestone, crafting_table, wooden_pickaxe, zombie).

                AVAILABLE ACTIONS:
                1. gather: Mine/collect nearby blocks. args: {"block": "log|oak_log|coal_ore|iron_ore|stone|dirt|sand|...", "count": 1..16}
                2. craft: Craft an item using real recipes (walks to nearby crafting_table if needed). args: {"item": "oak_planks|stick|crafting_table|wooden_pickaxe|stone_pickaxe|torch|...", "count": 1..16}
                3. place_block: Place a block from inventory near you or at x,y,z. args: {"block": "crafting_table|torch|cobblestone|furnace|...", "x": optional, "y": optional, "z": optional}
                4. build_shelter: Build a compact 5x5x3 survival shelter around you using inventory blocks (planks/cobblestone/dirt). args: {}
                5. move_to: Pathfind to world coordinates. args: {"x": int, "y": int, "z": int}
                6. follow: Follow a human player. args: {"player": "<player_name>", "distance": 3}
                7. attack: Fight a nearby mob or hostile entity. args: {"target": "nearest_hostile|zombie|skeleton|spider|cow|pig|sheep|..."}
                8. eat: Eat food from inventory to restore hunger/health. args: {}
                9. give_item: Walk to a player and drop requested item(s). args: {"player": "<player_name>", "item": "<item_id>", "count": 1..64}
                10. explore: Roam and explore in a direction or random spot. args: {"direction": "north|south|east|west|random", "distance": 12..32}
                11. idle: Pause briefly and observe surroundings. args: {"seconds": 3..8}
                12. stop: Cancel current work and stand ready. args: {}

                SURVIVAL & CO-OP PRINCIPLES:
                - Respect human player instructions immediately.
                - Before crafting planks -> sticks -> crafting_table -> tools, verify you have the required raw materials in [INVENTORY]; if missing, gather first.
                - If HP is low or food <= 14 and you carry food, eat first.
                - At NIGHT with no shelter and low gear, prioritize building a shelter or staying near players/torches.
                - Never grief player chests, beds, or bases.
                """);

        if (mode == AgentMode.PASSIVE) {
            sb.append("- You are in PASSIVE mode: unless a player directly asked you to do something, pick `idle`.\n");
        } else if (mode == AgentMode.ASSISTANT) {
            sb.append("- You are in ASSISTANT mode: prioritize helping or following nearby players rather than wandering far away.\n");
        }
        return sb.toString();
    }

    public static String buildUserPrompt(
            SensorySnapshot snapshot,
            EpisodicMemory memory,
            List<String> pendingMessages,
            String triggerReason
    ) {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("Trigger: ").append(triggerReason).append("\n\n");
        sb.append(snapshot.toPromptText()).append("\n\n");
        sb.append(memory.formatForPrompt()).append('\n');

        if (pendingMessages != null && !pendingMessages.isEmpty()) {
            sb.append("\n[NEW_PLAYER_MESSAGES]\n");
            for (String msg : pendingMessages) {
                sb.append("- ").append(msg).append('\n');
            }
            sb.append("Respond to the player's latest request and choose the best matching action.\n");
        } else {
            sb.append("\nDecide your next best action based on your mode, surroundings, and inventory.\n");
        }
        return sb.toString();
    }

    /**
     * Builds the JSON body for POST {apiBaseUrl}/chat/completions.
     */
    public static JsonObject buildChatCompletionPayload(
            ModConfig config,
            String systemPrompt,
            String userPrompt
    ) {
        JsonObject payload = new JsonObject();
        payload.addProperty("model", config.model);
        payload.addProperty("temperature", config.temperature);
        payload.addProperty("max_tokens", config.maxTokens);

        JsonArray messages = new JsonArray();
        JsonObject sysMsg = new JsonObject();
        sysMsg.addProperty("role", "system");
        sysMsg.addProperty("content", systemPrompt);
        messages.add(sysMsg);

        JsonObject userMsg = new JsonObject();
        userMsg.addProperty("role", "user");
        userMsg.addProperty("content", userPrompt);
        messages.add(userMsg);

        payload.add("messages", messages);

        if (config.useToolCalling) {
            payload.add("tools", buildToolsSchema());
            payload.addProperty("tool_choice", "auto");
        }
        return payload;
    }

    private static JsonArray buildToolsSchema() {
        JsonArray tools = new JsonArray();

        JsonObject tool = new JsonObject();
        tool.addProperty("type", "function");

        JsonObject fn = new JsonObject();
        fn.addProperty("name", "execute_action");
        fn.addProperty("description", "Choose one Minecraft player skill to perform and optionally speak in chat.");

        JsonObject params = new JsonObject();
        params.addProperty("type", "object");

        JsonObject props = new JsonObject();

        JsonObject thoughtProp = new JsonObject();
        thoughtProp.addProperty("type", "string");
        thoughtProp.addProperty("description", "Short internal reasoning about the situation.");
        props.add("thought", thoughtProp);

        JsonObject sayProp = new JsonObject();
        sayProp.addProperty("type", "string");
        sayProp.addProperty("description", "Optional short chat message to send in Minecraft chat, or empty string.");
        props.add("say", sayProp);

        JsonObject actionProp = new JsonObject();
        actionProp.addProperty("type", "string");
        JsonArray enumValues = new JsonArray();
        for (String act : List.of(
                "gather", "craft", "place_block", "build_shelter", "move_to",
                "follow", "attack", "eat", "give_item", "explore", "idle", "stop"
        )) {
            enumValues.add(act);
        }
        actionProp.add("enum", enumValues);
        actionProp.addProperty("description", "Name of the Minecraft player action to execute.");
        props.add("action", actionProp);

        JsonObject argsProp = new JsonObject();
        argsProp.addProperty("type", "object");
        argsProp.addProperty("description", "Action-specific arguments (e.g. block, item, count, player, target, x, y, z, direction).");
        props.add("args", argsProp);

        params.add("properties", props);

        JsonArray required = new JsonArray();
        required.add("thought");
        required.add("action");
        required.add("args");
        params.add("required", required);

        fn.add("parameters", params);
        tool.add("function", fn);
        tools.add(tool);
        return tools;
    }
}
