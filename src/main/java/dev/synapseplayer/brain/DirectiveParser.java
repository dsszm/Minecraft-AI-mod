package dev.synapseplayer.brain;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parses OpenAI-compatible Chat Completions responses into an {@link ActionDirective}.
 * <p>
 * Supports both:
 * <ol>
 *   <li>Native OpenAI {@code tool_calls} (function calling) payloads</li>
 *   <li>Raw or markdown-fenced JSON inside {@code message.content} (for local Ollama / smaller models)</li>
 *   <li>Graceful plain-text fallback (treats plain reply as {@code say} with {@code idle} action)</li>
 * </ol>
 */
public final class DirectiveParser {
    private static final Gson GSON = new Gson();

    private DirectiveParser() {
    }

    /**
     * Parses a complete OpenAI Chat Completions JSON response body.
     */
    public static ActionDirective parseCompletionResponse(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return new ActionDirective("Empty LLM response", "", "idle", Map.of());
        }
        JsonObject root = JsonParser.parseString(responseBody).getAsJsonObject();
        JsonArray choices = root.getAsJsonArray("choices");
        if (choices == null || choices.isEmpty()) {
            return new ActionDirective("No choices in response", "", "idle", Map.of());
        }
        JsonObject message = choices.get(0).getAsJsonObject().getAsJsonObject("message");
        if (message == null) {
            return new ActionDirective("Missing message object", "", "idle", Map.of());
        }

        String contentText = extractString(message, "content");

        // 1. Prefer native OpenAI tool_calls if present
        if (message.has("tool_calls") && message.get("tool_calls").isJsonArray()) {
            JsonArray toolCalls = message.getAsJsonArray("tool_calls");
            if (!toolCalls.isEmpty()) {
                JsonObject firstCall = toolCalls.get(0).getAsJsonObject();
                JsonObject fn = firstCall.getAsJsonObject("function");
                if (fn != null) {
                    String fnName = extractString(fn, "name");
                    String rawArgs = extractString(fn, "arguments");
                    Map<String, Object> argMap = parseArgumentsToMap(rawArgs);

                    String thought = popString(argMap, "thought", contentText);
                    String say = popString(argMap, "say", "");

                    // If model called our unified "execute_action" wrapper OR a direct skill function
                    if ("execute_action".equalsIgnoreCase(fnName)) {
                        String innerAction = popString(argMap, "action", "idle");
                        Map<String, Object> innerArgs = extractNestedMap(argMap, "args");
                        if (innerArgs.isEmpty()) {
                            innerArgs = argMap;
                        }
                        return new ActionDirective(thought, say, innerAction, innerArgs);
                    }
                    return new ActionDirective(thought, say, fnName, argMap);
                }
            }
        }

        // 2. Fallback: parse JSON object embedded in message.content
        return parseContentText(contentText);
    }

    /**
     * Parses raw text content that may contain raw JSON, a ```json fenced block, or plain speech.
     */
    public static ActionDirective parseContentText(String content) {
        if (content == null || content.isBlank()) {
            return new ActionDirective("", "", "idle", Map.of());
        }
        // Strip <think>...</think> chain-of-thought blocks emitted by DeepSeek-R1 / Qwen3 models
        String stripped = stripThinkTags(content);
        String candidate = extractJsonObjectSlice(stripped);
        if (candidate != null) {
            try {
                JsonElement parsed = JsonParser.parseString(candidate);
                if (parsed.isJsonObject()) {
                    return fromDirectiveJson(parsed.getAsJsonObject());
                }
            } catch (JsonSyntaxException ignored) {
                // Fall through to plain chat fallback
            }
        }

        // Plain-text fallback: speak the trimmed text safely without crashing
        String cleanSpeech = stripped.replace('\n', ' ').trim();
        if (cleanSpeech.length() > 160) {
            cleanSpeech = cleanSpeech.substring(0, 157) + "...";
        }
        return new ActionDirective("Plain text fallback", cleanSpeech, "idle", Map.of());
    }

    static String stripThinkTags(String text) {
        String out = text;
        while (true) {
            int start = out.indexOf("<think>");
            if (start < 0) break;
            int end = out.indexOf("</think>", start);
            if (end < 0) {
                out = out.substring(0, start);
                break;
            }
            out = out.substring(0, start) + out.substring(end + "</think>".length());
        }
        return out.trim();
    }

    private static ActionDirective fromDirectiveJson(JsonObject obj) {
        String thought = extractString(obj, "thought");
        String say = extractString(obj, "say");
        String action = extractString(obj, "action");
        if (action.isEmpty()) {
            action = extractString(obj, "skill");
        }
        if (action.isEmpty()) {
            action = "idle";
        }

        Map<String, Object> args = new LinkedHashMap<>();
        if (obj.has("args") && obj.get("args").isJsonObject()) {
            args.putAll(jsonObjectToMap(obj.getAsJsonObject("args")));
        } else if (obj.has("params") && obj.get("params").isJsonObject()) {
            args.putAll(jsonObjectToMap(obj.getAsJsonObject("params")));
        } else {
            // Copy flat extra parameters (e.g., target, count, x, y, z) into args
            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                String k = entry.getKey();
                if (!k.equals("thought") && !k.equals("say") && !k.equals("action") && !k.equals("skill")) {
                    args.put(k, unwrapJsonElement(entry.getValue()));
                }
            }
        }
        return new ActionDirective(thought, say, action, args);
    }

    private static Map<String, Object> parseArgumentsToMap(String rawArgs) {
        if (rawArgs == null || rawArgs.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            JsonElement elem = JsonParser.parseString(rawArgs);
            if (elem.isJsonObject()) {
                return jsonObjectToMap(elem.getAsJsonObject());
            }
        } catch (JsonSyntaxException ignored) {
            String sliced = extractJsonObjectSlice(rawArgs);
            if (sliced != null) {
                try {
                    JsonElement elem = JsonParser.parseString(sliced);
                    if (elem.isJsonObject()) {
                        return jsonObjectToMap(elem.getAsJsonObject());
                    }
                } catch (JsonSyntaxException ignoredAgain) {
                    return new LinkedHashMap<>();
                }
            }
        }
        return new LinkedHashMap<>();
    }

    private static Map<String, Object> jsonObjectToMap(JsonObject obj) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            map.put(entry.getKey(), unwrapJsonElement(entry.getValue()));
        }
        return map;
    }

    private static Object unwrapJsonElement(JsonElement el) {
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (el.isJsonPrimitive()) {
            var p = el.getAsJsonPrimitive();
            if (p.isBoolean()) return p.getAsBoolean();
            if (p.isNumber()) return p.getAsDouble();
            return p.getAsString();
        }
        if (el.isJsonObject()) {
            return jsonObjectToMap(el.getAsJsonObject());
        }
        return GSON.fromJson(el, Object.class);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> extractNestedMap(Map<String, Object> parent, String key) {
        Object value = parent.remove(key);
        if (value instanceof Map<?, ?> nested) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : nested.entrySet()) {
                result.put(String.valueOf(e.getKey()), e.getValue());
            }
            return result;
        }
        return new LinkedHashMap<>();
    }

    private static String popString(Map<String, Object> map, String key, String fallback) {
        Object val = map.remove(key);
        if (val == null) {
            return fallback == null ? "" : fallback;
        }
        return String.valueOf(val).trim();
    }

    private static String extractString(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return "";
        }
        JsonElement el = obj.get(key);
        return el.isJsonPrimitive() ? el.getAsString() : "";
    }

    /**
     * Extracts the first balanced JSON object `{...}` from a string, handling markdown fences and surrounding prose.
     */
    static String extractJsonObjectSlice(String text) {
        int start = text.indexOf('{');
        if (start < 0) {
            return null;
        }
        boolean inString = false;
        boolean escaped = false;
        int depth = 0;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inString) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (!inString) {
                if (c == '{') {
                    depth++;
                } else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        return text.substring(start, i + 1);
                    }
                }
            }
        }
        return null;
    }
}
