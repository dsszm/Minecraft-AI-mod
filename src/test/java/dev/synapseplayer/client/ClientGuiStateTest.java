package dev.synapseplayer.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClientGuiStateTest {

    @Test
    void parsesSyncedAgentsAndConfigCleanly() {
        String json = """
                {
                  "agents": [
                    {
                      "name": "LingXi",
                      "mode": "autonomous",
                      "hp": 19.5,
                      "maxHp": 20.0,
                      "food": 18,
                      "x": -74,
                      "y": 65,
                      "z": 7,
                      "task": "gather(log 2/8)",
                      "thinking": true,
                      "lastThought": "Chopping wood for crafting table",
                      "lastOutcome": "Started gathering",
                      "lastError": "",
                      "persona": "友善队友"
                    }
                  ],
                  "config": {
                    "apiBaseUrl": "https://api.deepseek.com/v1",
                    "model": "deepseek-chat",
                    "hasApiKey": true,
                    "maskedApiKey": "sk-9...ee94",
                    "language": "zh-CN",
                    "thinkIntervalTicks": 100,
                    "useToolCalling": true,
                    "defaultPersona": "默认人设"
                  }
                }
                """;

        ClientGuiState.applySyncJson(json);
        assertEquals(1, ClientGuiState.getAgents().size());
        ClientGuiState.AgentView a = ClientGuiState.getAgents().get(0);
        assertEquals("LingXi", a.name());
        assertEquals("gather(log 2/8)", a.task());
        assertTrue(a.thinking());

        ClientGuiState.ConfigView cfg = ClientGuiState.getConfig();
        assertEquals("deepseek-chat", cfg.model());
        assertTrue(cfg.hasApiKey());
        assertEquals("sk-9...ee94", cfg.maskedApiKey());
    }
}
