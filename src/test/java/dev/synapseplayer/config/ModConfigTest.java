package dev.synapseplayer.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ModConfigTest {

    @Test
    void createsPersistsAndSanitizesConfig(@TempDir Path tempDir) {
        Path cfgPath = tempDir.resolve("synapseplayer.json");
        ConfigManager manager = new ConfigManager(cfgPath);

        ModConfig created = manager.loadOrCreate();
        assertEquals("https://api.openai.com/v1", created.normalizedBaseUrl());
        assertTrue(cfgPath.toFile().exists());

        created.apiBaseUrl = "http://localhost:11434/v1///";
        created.apiKey = "sk-1234567890abcdef";
        created.maxPathfindNodes = 99999; // Should clamp to 2000
        manager.save();

        ConfigManager reloadedMgr = new ConfigManager(cfgPath);
        ModConfig reloaded = reloadedMgr.loadOrCreate();
        assertEquals("http://localhost:11434/v1", reloaded.normalizedBaseUrl());
        assertEquals("sk-1...cdef", reloaded.maskedApiKey());
        assertEquals(2000, reloaded.maxPathfindNodes);
    }
}
