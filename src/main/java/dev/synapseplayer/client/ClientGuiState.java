package dev.synapseplayer.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Client-side view model holding the latest server-synced AI players, configuration summary, and toast feedback.
 */
public final class ClientGuiState {

    public record AgentView(
            String name,
            String mode,
            double hp,
            double maxHp,
            int food,
            int x,
            int y,
            int z,
            String task,
            boolean thinking,
            String lastThought,
            String lastOutcome,
            String lastError,
            String persona
    ) {
    }

    public record ConfigView(
            String apiBaseUrl,
            String model,
            boolean hasApiKey,
            String maskedApiKey,
            String language,
            int thinkIntervalTicks,
            boolean useToolCalling,
            String defaultPersona
    ) {
        public static ConfigView empty() {
            return new ConfigView("https://api.deepseek.com/v1", "deepseek-chat", false,
                    "<未设置>", "zh-CN", 100, true, "");
        }
    }

    private static List<AgentView> agents = Collections.emptyList();
    private static ConfigView config = ConfigView.empty();
    private static String toastMessage = "";
    private static boolean toastSuccess = true;
    private static long toastTimestampMs = 0L;
    private static long syncVersion = 0L;

    private ClientGuiState() {
    }

    public static void applySyncJson(String rawJson) {
        try {
            JsonObject root = JsonParser.parseString(rawJson).getAsJsonObject();

            List<AgentView> parsedAgents = new ArrayList<>();
            if (root.has("agents") && root.get("agents").isJsonArray()) {
                JsonArray arr = root.getAsJsonArray("agents");
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) continue;
                    JsonObject o = el.getAsJsonObject();
                    parsedAgents.add(new AgentView(
                            s(o, "name"),
                            s(o, "mode"),
                            d(o, "hp", 20.0),
                            d(o, "maxHp", 20.0),
                            i(o, "food", 20),
                            i(o, "x", 0),
                            i(o, "y", 64),
                            i(o, "z", 0),
                            s(o, "task"),
                            b(o, "thinking", false),
                            s(o, "lastThought"),
                            s(o, "lastOutcome"),
                            s(o, "lastError"),
                            s(o, "persona")
                    ));
                }
            }
            agents = Collections.unmodifiableList(parsedAgents);

            if (root.has("config") && root.get("config").isJsonObject()) {
                JsonObject c = root.getAsJsonObject("config");
                config = new ConfigView(
                        s(c, "apiBaseUrl"),
                        s(c, "model"),
                        b(c, "hasApiKey", false),
                        s(c, "maskedApiKey"),
                        s(c, "language"),
                        i(c, "thinkIntervalTicks", 100),
                        b(c, "useToolCalling", true),
                        s(c, "defaultPersona")
                );
            }
            syncVersion++;
        } catch (Exception ignored) {
            // Ignore malformed payloads
        }
    }

    public static void applyToastJson(String rawJson) {
        try {
            JsonObject obj = JsonParser.parseString(rawJson).getAsJsonObject();
            toastSuccess = b(obj, "success", true);
            toastMessage = s(obj, "message");
            toastTimestampMs = System.currentTimeMillis();
        } catch (Exception ignored) {
            // Ignore
        }
    }

    public static List<AgentView> getAgents() {
        return agents;
    }

    public static ConfigView getConfig() {
        return config;
    }

    public static long getSyncVersion() {
        return syncVersion;
    }

    public static String getToastMessage() {
        if (System.currentTimeMillis() - toastTimestampMs > 12_000L) {
            return "";
        }
        return toastMessage;
    }

    public static boolean isToastSuccess() {
        return toastSuccess;
    }

    public static void setLocalToast(boolean success, String message) {
        toastSuccess = success;
        toastMessage = message == null ? "" : message;
        toastTimestampMs = System.currentTimeMillis();
    }

    private static String s(JsonObject o, String key) {
        return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsString() : "";
    }

    private static int i(JsonObject o, String key, int def) {
        return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsInt() : def;
    }

    private static double d(JsonObject o, String key, double def) {
        return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsDouble() : def;
    }

    private static boolean b(JsonObject o, String key, boolean def) {
        return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsBoolean() : def;
    }
}
