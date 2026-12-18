package dev.synapseplayer;

import dev.synapseplayer.brain.OpenAiCompatibleClient;
import dev.synapseplayer.client.SynapsePlayerClient;
import dev.synapseplayer.command.SynapseCommands;
import dev.synapseplayer.config.ConfigManager;
import dev.synapseplayer.core.AiPlayerRegistry;
import dev.synapseplayer.network.SynapsePackets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Main Forge mod entrypoint for SynapsePlayer (灵犀玩家) on Minecraft 1.20.1.
 */
@Mod(SynapsePlayerMod.MOD_ID)
public final class SynapsePlayerMod {
    public static final String MOD_ID = "synapseplayer";
    public static final Logger LOGGER = LoggerFactory.getLogger("SynapsePlayer");

    private final ConfigManager configManager;
    private final OpenAiCompatibleClient llmClient;
    private final AiPlayerRegistry registry;

    public SynapsePlayerMod() {
        Path configPath = FMLPaths.CONFIGDIR.get().resolve("synapseplayer.json");
        this.configManager = new ConfigManager(configPath);
        this.configManager.loadOrCreate();

        this.llmClient = new OpenAiCompatibleClient();
        this.registry = new AiPlayerRegistry(configManager, llmClient);

        // Register Forge SimpleChannel GUI <-> Server packets
        SynapsePackets.register(registry, configManager, llmClient);

        IEventBus forgeBus = MinecraftForge.EVENT_BUS;
        forgeBus.addListener(this::onRegisterCommands);
        forgeBus.addListener(this::onServerTick);
        forgeBus.addListener(this::onServerChat);
        forgeBus.addListener(this::onServerStopping);

        // Register client-only hotkey & tick hooks safely without loading client classes on dedicated servers
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> SynapsePlayerClient.init(modBus));

        LOGGER.info("SynapsePlayer (Forge 1.20.1) initialized! Press K in-game for the GUI panel, or use /ai.");
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        SynapseCommands.register(event.getDispatcher(), registry, configManager);
    }

    private void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            registry.tickAll();
        }
    }

    private void onServerChat(ServerChatEvent event) {
        registry.handleHumanChat(event.getPlayer(), event.getRawText());
    }

    private void onServerStopping(ServerStoppingEvent event) {
        // Clean up active AI players when leaving a world / stopping server.
        // Note: Do NOT permanently terminate llmClient here, because in singleplayer
        // the mod constructor only runs once per game launch while ServerStoppingEvent runs on every world exit.
        LOGGER.info("Server stopping: despawning AI players cleanly...");
        registry.shutdownAll();
    }
}
