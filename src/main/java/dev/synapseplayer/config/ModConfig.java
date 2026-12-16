package dev.synapseplayer.config;

/**
 * Serializable configuration for SynapsePlayer.
 * Stored as JSON at config/synapseplayer.json.
 */
public class ModConfig {
    /** OpenAI-compatible Chat Completions API base URL (without trailing /chat/completions). */
    public String apiBaseUrl = "https://api.openai.com/v1";

    /**
     * API key for the LLM provider.
     * Leave blank for local Ollama / LM Studio, or set environment variable SYNAPSE_API_KEY / OPENAI_API_KEY.
     */
    public String apiKey = "";

    /** Model identifier, e.g. "gpt-4o-mini", "deepseek-chat", "qwen2.5:7b", "llama3.1:8b". */
    public String model = "gpt-4o-mini";

    /** Sampling temperature (lower = more deterministic tool choices). */
    public double temperature = 0.4;

    /** Maximum completion tokens per LLM decision turn. */
    public int maxTokens = 600;

    /** HTTP timeout in seconds for each LLM call. */
    public int requestTimeoutSeconds = 30;

    /**
     * Minimum ticks between autonomous deliberation cycles when idle (20 ticks = 1 second).
     * Player chat messages wake the AI immediately regardless of this interval.
     */
    public int thinkIntervalTicks = 100;

    /** Preferred chat & thought language: "zh-CN" or "en-US". */
    public String language = "zh-CN";

    /** Default personality prompt for newly spawned AI players. */
    public String defaultPersona = "你是一名友善、机智、乐于合作的《我的世界》生存玩家队友，说话自然简短，擅长采集、合成、建造与探险。";

    /** Upper limit on concurrent AI players to protect server TPS. */
    public int maxActiveAgents = 4;

    /** Whether regular server chat messages mentioning the AI's name wake it up. */
    public boolean enableChatMentions = true;

    /**
     * Safety guard: when false, AI avoids breaking player-valuable containers/blocks
     * such as chests, beds, furnaces, beacons, and spawners unless explicitly asked.
     */
    public boolean allowDestructiveActions = false;

    /** Maximum A* nodes expanded per pathfinding call to guarantee 20 TPS smoothness. */
    public int maxPathfindNodes = 400;

    /** Radius in blocks for scanning surrounding terrain & points of interest. */
    public int perceptionBlockRadius = 14;

    /** Radius in blocks for scanning surrounding entities. */
    public int perceptionEntityRadius = 24;

    /** Whether to send native OpenAI function-calling tools schema (auto-falls back to JSON content). */
    public boolean useToolCalling = true;

    /**
     * Resolves the effective API key: explicit config value takes precedence,
     * followed by SYNAPSE_API_KEY and OPENAI_API_KEY environment variables.
     */
    public String resolveApiKey() {
        if (apiKey != null && !apiKey.isBlank()) {
            return apiKey.trim();
        }
        String envSynapse = System.getenv("SYNAPSE_API_KEY");
        if (envSynapse != null && !envSynapse.isBlank()) {
            return envSynapse.trim();
        }
        String envOpenAi = System.getenv("OPENAI_API_KEY");
        if (envOpenAi != null && !envOpenAi.isBlank()) {
            return envOpenAi.trim();
        }
        return "";
    }

    /** Returns normalized base URL with no trailing slash. */
    public String normalizedBaseUrl() {
        if (apiBaseUrl == null || apiBaseUrl.isBlank()) {
            return "https://api.openai.com/v1";
        }
        String trimmed = apiBaseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    /** Returns masked API key safe for displaying in chat or logs. */
    public String maskedApiKey() {
        String key = resolveApiKey();
        if (key.isEmpty()) {
            return "<empty / local mode>";
        }
        if (key.length() <= 8) {
            return "****";
        }
        return key.substring(0, 4) + "..." + key.substring(key.length() - 4);
    }

    /** Clamps numeric parameters into safe runtime bounds after loading or editing. */
    public void sanitize() {
        if (apiBaseUrl == null || apiBaseUrl.isBlank()) {
            apiBaseUrl = "https://api.openai.com/v1";
        }
        if (model == null || model.isBlank()) {
            model = "gpt-4o-mini";
        }
        if (language == null || language.isBlank()) {
            language = "zh-CN";
        }
        if (defaultPersona == null || defaultPersona.isBlank()) {
            defaultPersona = "你是一名友善、机智、乐于合作的《我的世界》生存玩家队友。";
        }
        temperature = Math.max(0.0, Math.min(1.5, temperature));
        maxTokens = Math.max(128, Math.min(4096, maxTokens));
        requestTimeoutSeconds = Math.max(5, Math.min(120, requestTimeoutSeconds));
        thinkIntervalTicks = Math.max(20, Math.min(2400, thinkIntervalTicks));
        maxActiveAgents = Math.max(1, Math.min(16, maxActiveAgents));
        maxPathfindNodes = Math.max(64, Math.min(2000, maxPathfindNodes));
        perceptionBlockRadius = Math.max(6, Math.min(24, perceptionBlockRadius));
        perceptionEntityRadius = Math.max(8, Math.min(48, perceptionEntityRadius));
    }
}
