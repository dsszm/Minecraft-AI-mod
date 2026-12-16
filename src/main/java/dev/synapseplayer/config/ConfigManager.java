package dev.synapseplayer.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Handles loading, saving, and hot-reloading of {@link ModConfig}.
 */
public final class ConfigManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("SynapsePlayer/Config");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path configPath;
    private volatile ModConfig current;

    public ConfigManager(Path configPath) {
        this.configPath = configPath;
        this.current = new ModConfig();
    }

    public ModConfig get() {
        return current;
    }

    public Path getConfigPath() {
        return configPath;
    }

    public synchronized ModConfig loadOrCreate() {
        if (Files.notExists(configPath)) {
            ModConfig defaults = new ModConfig();
            defaults.sanitize();
            this.current = defaults;
            save();
            LOGGER.info("Created default SynapsePlayer config at {}", configPath);
            return current;
        }
        try {
            String raw = Files.readString(configPath, StandardCharsets.UTF_8);
            ModConfig parsed = GSON.fromJson(raw, ModConfig.class);
            if (parsed == null) {
                parsed = new ModConfig();
            }
            parsed.sanitize();
            this.current = parsed;
            LOGGER.info("Loaded SynapsePlayer config (model={}, endpoint={})",
                    parsed.model, parsed.normalizedBaseUrl());
        } catch (IOException | JsonParseException e) {
            LOGGER.error("Failed to read SynapsePlayer config at {}, using defaults", configPath, e);
            ModConfig fallback = new ModConfig();
            fallback.sanitize();
            this.current = fallback;
        }
        return current;
    }

    public synchronized void save() {
        try {
            Path parent = configPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            current.sanitize();
            Files.writeString(configPath, GSON.toJson(current), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.error("Failed to save SynapsePlayer config to {}", configPath, e);
        }
    }
}
