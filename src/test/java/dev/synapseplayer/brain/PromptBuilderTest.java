package dev.synapseplayer.brain;

import com.google.gson.JsonObject;
import dev.synapseplayer.config.ModConfig;
import dev.synapseplayer.perception.SensorySnapshot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PromptBuilderTest {

    @Test
    void formatsSnapshotAndValidOpenAiPayload() {
        ModConfig cfg = new ModConfig();
        cfg.model = "deepseek-chat";
        cfg.language = "zh-CN";
        cfg.useToolCalling = true;

        SensorySnapshot snap = new SensorySnapshot(
                "LingXi", "autonomous", "overworld", "plains", 6000L, false, "clear",
                12, 64, -8, 20f, 20f, 18, 5f, false, false, "wooden_axe",
                Map.of("oak_log", 8, "cobblestone", 12),
                List.of(new SensorySnapshot.EntitySighting("Steve", "player", 4.2, "N", 12, 64, -12, 20f)),
                List.of(), List.of(), List.of(),
                Map.of("oak_log", "6 nearby (closest 5.0m at 15,64,-8)"),
                "idle", "Spawned"
        );

        String snapText = snap.toPromptText();
        assertTrue(snapText.contains("oak_logx8"));
        assertTrue(snapText.contains("Steve(player, 4.2m N"));

        String sys = PromptBuilder.buildSystemPrompt("LingXi", cfg.defaultPersona, AgentMode.AUTONOMOUS, cfg);
        assertTrue(sys.contains("Simplified Chinese"));

        EpisodicMemory mem = new EpisodicMemory(8);
        String user = PromptBuilder.buildUserPrompt(snap, mem, List.of("Steve: 帮我做个工作台"), "player_chat");
        assertTrue(user.contains("帮我做个工作台"));

        JsonObject payload = PromptBuilder.buildChatCompletionPayload(cfg, sys, user);
        assertEquals("deepseek-chat", payload.get("model").getAsString());
        assertEquals(2, payload.getAsJsonArray("messages").size());
        assertTrue(payload.has("tools"));
    }
}
