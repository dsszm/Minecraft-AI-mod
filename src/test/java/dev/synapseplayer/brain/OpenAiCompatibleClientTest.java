package dev.synapseplayer.brain;

import dev.synapseplayer.config.ModConfig;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class OpenAiCompatibleClientTest {

    @Test
    void recoversCleanlyAfterShutdownWithoutRejectedExecution() throws Exception {
        OpenAiCompatibleClient client = new OpenAiCompatibleClient();
        // Simulate single-player world exit calling shutdown()
        client.shutdown();

        ModConfig cfg = new ModConfig();
        cfg.apiBaseUrl = "https://api.deepseek.com/v1";
        cfg.apiKey = ""; // Triggers local fast validation without network
        cfg.model = "deepseek-chat";

        // Must NOT throw RejectedExecutionException even after shutdown()
        LlmResult result = assertDoesNotThrow(() ->
                client.requestDecision(cfg, "sys", "user").get(5, TimeUnit.SECONDS)
        );
        assertFalse(result.success());
        assertTrue(result.errorMessage().contains("API Key"));

        // Also test connection recovery on invalid port (exercises actual async HttpClient worker recreation)
        cfg.apiBaseUrl = "http://127.0.0.1:1/v1";
        OpenAiCompatibleClient.ConnectionTestResult testRes = assertDoesNotThrow(() ->
                client.testConnection(cfg).get(5, TimeUnit.SECONDS)
        );
        assertFalse(testRes.success());
        assertFalse(testRes.message().contains("RejectedExecutionException"));
    }
}
