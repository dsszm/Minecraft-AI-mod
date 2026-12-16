package dev.synapseplayer.brain;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.synapseplayer.config.ModConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Non-blocking Java 17 HttpClient for any OpenAI-compatible Chat Completions endpoint
 * (DeepSeek, Ollama, OpenAI, LM Studio, Qwen/DashScope, SiliconFlow, OpenRouter, vLLM).
 * <p>
 * Lazily maintains daemon worker threads so switching single-player worlds never kills the pool.
 */
public final class OpenAiCompatibleClient {
    private static final Logger LOGGER = LoggerFactory.getLogger("SynapsePlayer/LLM");
    private static final Gson GSON = new Gson();

    public record ConnectionTestResult(boolean success, String message, long latencyMs) {
    }

    private final Object lock = new Object();
    private ExecutorService executor;
    private HttpClient httpClient;

    public OpenAiCompatibleClient() {
        ensureHttpClient();
    }

    private HttpClient ensureHttpClient() {
        synchronized (lock) {
            if (httpClient == null || executor == null || executor.isShutdown() || executor.isTerminated()) {
                this.executor = Executors.newFixedThreadPool(2, r -> {
                    Thread t = new Thread(r, "synapseplayer-llm-worker");
                    t.setDaemon(true);
                    return t;
                });
                this.httpClient = HttpClient.newBuilder()
                        .executor(executor)
                        .connectTimeout(Duration.ofSeconds(10))
                        .build();
            }
            return httpClient;
        }
    }

    public CompletableFuture<LlmResult> requestDecision(
            ModConfig config,
            String systemPrompt,
            String userPrompt
    ) {
        long startNanos = System.nanoTime();
        String baseUrl = config.normalizedBaseUrl();
        String endpoint = baseUrl.endsWith("/chat/completions")
                ? baseUrl
                : baseUrl + "/chat/completions";

        URI uri;
        try {
            uri = URI.create(endpoint);
        } catch (IllegalArgumentException e) {
            return CompletableFuture.completedFuture(
                    LlmResult.failure("API 地址格式错误: " + endpoint, 0)
            );
        }

        String apiKey = config.resolveApiKey();
        if (apiKey.isEmpty() && !isLocalEndpoint(baseUrl)) {
            return CompletableFuture.completedFuture(
                    LlmResult.failure("未设置 API Key！请按 K 键打开面板配置（本地 Ollama 除外）。", 0)
            );
        }

        boolean reasoningModel = isReasoningModel(config.model);
        JsonObject payload = PromptBuilder.buildChatCompletionPayload(config, systemPrompt, userPrompt);
        if (reasoningModel) {
            payload.remove("tools");
            payload.remove("tool_choice");
            payload.remove("temperature");
        }

        String bodyJson = GSON.toJson(payload);
        HttpRequest request = buildPostRequest(uri, apiKey, bodyJson, config.requestTimeoutSeconds);

        try {
            HttpClient client = ensureHttpClient();
            return client.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .handle((response, throwable) -> {
                        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
                        if (throwable != null) {
                            Throwable cause = throwable.getCause() != null ? throwable.getCause() : throwable;
                            LOGGER.warn("LLM request to {} failed after {}ms: {}", endpoint, elapsedMs, cause.getMessage());
                            return LlmResult.failure("网络请求失败: " + cause.getMessage(), elapsedMs);
                        }

                        int status = response.statusCode();
                        String respBody = response.body() == null ? "" : response.body();
                        if (status < 200 || status >= 300) {
                            // Auto-fallback if provider rejects OpenAI `tools` parameter
                            if (status == 400 && config.useToolCalling && !reasoningModel
                                    && respBody.toLowerCase(Locale.ROOT).contains("tool")) {
                                LOGGER.info("Provider rejected `tools` with HTTP 400; retrying in plain JSON mode.");
                                return requestWithoutToolsSync(config, uri, apiKey, systemPrompt, userPrompt, startNanos);
                            }
                            String readableErr = extractApiErrorMessage(respBody);
                            LOGGER.warn("LLM HTTP {} from {} (model={}): {}", status, endpoint, config.model, readableErr);
                            return LlmResult.failure("HTTP " + status + " (" + config.model + "): " + readableErr, elapsedMs);
                        }

                        try {
                            ActionDirective directive = DirectiveParser.parseCompletionResponse(respBody);
                            return LlmResult.ok(directive, elapsedMs);
                        } catch (Exception e) {
                            LOGGER.warn("Failed to parse LLM response: {}", e.getMessage());
                            return LlmResult.failure("解析响应失败: " + e.getMessage(), elapsedMs);
                        }
                    });
        } catch (Throwable t) {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            LOGGER.error("Failed to dispatch LLM request: {}", t.getMessage(), t);
            return CompletableFuture.completedFuture(LlmResult.failure("请求调度异常: " + t.getMessage(), elapsedMs));
        }
    }

    /**
     * Performs a lightweight real API connectivity check for the in-game GUI "Test Connection" button.
     */
    public CompletableFuture<ConnectionTestResult> testConnection(ModConfig config) {
        long startNanos = System.nanoTime();
        String baseUrl = config.normalizedBaseUrl();
        String endpoint = baseUrl.endsWith("/chat/completions")
                ? baseUrl
                : baseUrl + "/chat/completions";

        URI uri;
        try {
            uri = URI.create(endpoint);
        } catch (IllegalArgumentException e) {
            return CompletableFuture.completedFuture(
                    new ConnectionTestResult(false, "API 地址无效: " + endpoint, 0));
        }

        String apiKey = config.resolveApiKey();
        if (apiKey.isEmpty() && !isLocalEndpoint(baseUrl)) {
            return CompletableFuture.completedFuture(
                    new ConnectionTestResult(false, "API Key 为空，请填写后再测试。", 0));
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("model", config.model);
        payload.addProperty("max_tokens", 16);
        JsonArray messages = new JsonArray();
        JsonObject msg = new JsonObject();
        msg.addProperty("role", "user");
        msg.addProperty("content", "Reply with OK");
        messages.add(msg);
        payload.add("messages", messages);

        HttpRequest req = buildPostRequest(uri, apiKey, GSON.toJson(payload), Math.min(20, config.requestTimeoutSeconds));
        try {
            HttpClient client = ensureHttpClient();
            return client.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .handle((resp, err) -> {
                        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
                        if (err != null) {
                            Throwable cause = err.getCause() != null ? err.getCause() : err;
                            return new ConnectionTestResult(false, "网络异常: " + cause.getMessage(), elapsedMs);
                        }
                        int status = resp.statusCode();
                        if (status >= 200 && status < 300) {
                            return new ConnectionTestResult(true,
                                    "连接成功！模型 " + config.model + " 正常响应 (" + elapsedMs + "ms)", elapsedMs);
                        }
                        String detail = extractApiErrorMessage(resp.body());
                        return new ConnectionTestResult(false,
                                "HTTP " + status + ": " + detail, elapsedMs);
                    });
        } catch (Throwable t) {
            return CompletableFuture.completedFuture(
                    new ConnectionTestResult(false, "请求异常: " + t.getMessage(), 0));
        }
    }

    private LlmResult requestWithoutToolsSync(
            ModConfig config,
            URI uri,
            String apiKey,
            String systemPrompt,
            String userPrompt,
            long startNanos
    ) {
        try {
            JsonObject payload = PromptBuilder.buildChatCompletionPayload(config, systemPrompt, userPrompt);
            payload.remove("tools");
            payload.remove("tool_choice");
            HttpRequest req = buildPostRequest(uri, apiKey, GSON.toJson(payload), config.requestTimeoutSeconds);
            HttpResponse<String> resp = ensureHttpClient().send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                return LlmResult.ok(DirectiveParser.parseCompletionResponse(resp.body()), elapsedMs);
            }
            return LlmResult.failure("Fallback HTTP " + resp.statusCode() + ": " + extractApiErrorMessage(resp.body()), elapsedMs);
        } catch (Exception e) {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            return LlmResult.failure("Fallback error: " + e.getMessage(), elapsedMs);
        }
    }

    private static HttpRequest buildPostRequest(URI uri, String apiKey, String jsonBody, int timeoutSeconds) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        if (apiKey != null && !apiKey.isEmpty()) {
            builder.header("Authorization", "Bearer " + apiKey);
        }
        return builder.build();
    }

    private static boolean isLocalEndpoint(String baseUrl) {
        String lower = baseUrl.toLowerCase(Locale.ROOT);
        return lower.contains("localhost") || lower.contains("127.0.0.1") || lower.contains("0.0.0.0");
    }

    private static boolean isReasoningModel(String model) {
        if (model == null) return false;
        String m = model.toLowerCase(Locale.ROOT);
        return m.contains("reasoner") || m.startsWith("o1") || m.startsWith("o3");
    }

    private static String extractApiErrorMessage(String body) {
        if (body == null || body.isBlank()) {
            return "空响应";
        }
        try {
            JsonElement root = JsonParser.parseString(body);
            if (root.isJsonObject()) {
                JsonObject obj = root.getAsJsonObject();
                if (obj.has("error") && obj.get("error").isJsonObject()) {
                    JsonObject err = obj.getAsJsonObject("error");
                    if (err.has("message") && err.get("message").isJsonPrimitive()) {
                        return err.get("message").getAsString();
                    }
                }
                if (obj.has("message") && obj.get("message").isJsonPrimitive()) {
                    return obj.get("message").getAsString();
                }
            }
        } catch (Exception ignored) {
            // fall through to snippet
        }
        String flat = body.replace('\n', ' ').trim();
        return flat.length() > 160 ? flat.substring(0, 157) + "..." : flat;
    }

    /**
     * Releases current worker pool; future requests automatically recreate a fresh pool if needed.
     */
    public void shutdown() {
        synchronized (lock) {
            if (executor != null) {
                executor.shutdownNow();
                executor = null;
            }
            httpClient = null;
        }
    }
}
