package dev.synapseplayer.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.synapseplayer.network.SynapsePackets;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import org.lwjgl.glfw.GLFW;

/**
 * Client-side Forge setup registering the hotkey (default: K) and opening the in-game control panel.
 */
public final class SynapsePlayerClient {
    private static KeyMapping openPanelKey;

    private SynapsePlayerClient() {
    }

    public static void init(IEventBus modEventBus) {
        modEventBus.addListener(SynapsePlayerClient::onRegisterKeyMappings);
        MinecraftForge.EVENT_BUS.addListener(SynapsePlayerClient::onClientTick);
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        openPanelKey = new KeyMapping(
                "key.synapseplayer.open_gui",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_K,
                "category.synapseplayer"
        );
        event.register(openPanelKey);
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || openPanelKey == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        while (openPanelKey.consumeClick()) {
            if (client.player != null && client.screen == null) {
                openControlScreen(client);
            }
        }
    }

    public static void openControlScreen(Minecraft client) {
        if (ClientPacketHandler.canSendToServer()) {
            SynapsePackets.CHANNEL.sendToServer(new SynapsePackets.C2SRequestStatePacket());
        }
        client.setScreen(new SynapseControlScreen());
    }
}
