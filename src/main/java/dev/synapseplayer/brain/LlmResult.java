package dev.synapseplayer.brain;

/**
 * Outcome wrapper for an asynchronous LLM inference request.
 */
public record LlmResult(
        boolean success,
        ActionDirective directive,
        String errorMessage,
        long latencyMs
) {
    public static LlmResult ok(ActionDirective directive, long latencyMs) {
        return new LlmResult(true, directive, "", latencyMs);
    }

    public static LlmResult failure(String errorMessage, long latencyMs) {
        return new LlmResult(false, null, errorMessage == null ? "Unknown error" : errorMessage, latencyMs);
    }
}
