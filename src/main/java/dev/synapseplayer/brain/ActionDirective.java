package dev.synapseplayer.brain;

import java.util.Collections;
import java.util.Map;

/**
 * Validated, structured decision returned by the LLM deliberative layer.
 */
public record ActionDirective(
        String thought,
        String say,
        String action,
        Map<String, Object> args
) {
    public ActionDirective {
        thought = thought == null ? "" : thought.trim();
        say = say == null ? "" : say.trim();
        action = (action == null || action.isBlank()) ? "idle" : action.trim().toLowerCase();
        args = args == null ? Collections.emptyMap() : Collections.unmodifiableMap(args);
    }

    public String getStringArg(String key, String defaultValue) {
        Object val = args.get(key);
        if (val == null) {
            return defaultValue;
        }
        String s = String.valueOf(val).trim();
        return s.isEmpty() ? defaultValue : s;
    }

    public int getIntArg(String key, int defaultValue) {
        Object val = args.get(key);
        if (val instanceof Number n) {
            return n.intValue();
        }
        if (val instanceof String s) {
            try {
                return (int) Math.round(Double.parseDouble(s.trim()));
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    public double getDoubleArg(String key, double defaultValue) {
        Object val = args.get(key);
        if (val instanceof Number n) {
            return n.doubleValue();
        }
        if (val instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    public boolean hasSay() {
        return !say.isEmpty();
    }
}
