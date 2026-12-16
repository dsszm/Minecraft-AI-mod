package dev.synapseplayer;

import dev.synapseplayer.brain.OpenAiCompatibleClient;
import dev.synapseplayer.command.SynapseCommands;
import dev.synapseplayer.config.ConfigManager;
import dev.synapseplayer.core.AiPlayerRegistry;
import dev.synapseplayer.network.SynapsePackets;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Main Fabric mod entrypoint for SynapsePlayer (灵犀玩家).
 */
public final class SynapsePlayerMod implements ModInitializer {
    public static final String MOD_ID = "synapseplayer";
    public static final Logger LOGGER = LoggerFactory.getLogger("SynapsePlayer");

    private ConfigManager configManager;
    private OpenAiCompatibleClient llmClient;
    private AiPlayerRegistry registry;

    @Override
    public void onInitialize() {
        Path configPath = FabricLoader.getInstance().getConfigDir().resolve("synapseplayer.json");
        this.configManager = new ConfigManager(configPath);
        this.configManager.loadOrCreate();

        this.llmClient = new OpenAiCompatibleClient();
        this.registry = new AiPlayerRegistry(configManager, llmClient);

        // Register GUI <-> Server network handlers
        SynapsePackets.registerServerReceivers(registry, configManager, llmClient);

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                SynapseCommands.register(dispatcher, registry, configManager)
        );

        ServerTickEvents.END_SERVER_TICK.register(server -> registry.tickAll());

        ServerMessageEvents.CHAT_MESSAGE.register((signedMessage, sender, params) ->
                registry.handleHumanChat(sender, signedMessage.getContent().getString())
        );

        // Clean up active AI players when leaving a world / stopping server.
        // Note: Do NOT permanently terminate llmClient here, because in singleplayer
        // onInitialize() only runs once per game launch while SERVER_STOPPING runs on every world exit.
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            LOGGER.info("Server stopping: despawning AI players cleanly...");
            registry.shutdownAll();
        });

        LOGGER.info("SynapsePlayer initialized! Press K in-game for the GUI panel, or use /ai.");
    }
}
