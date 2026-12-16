package dev.synapseplayer.client;

import dev.synapseplayer.network.SynapsePackets;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/**
 * Client-side Fabric entrypoint registering the hotkey (default: K) and S2C GUI sync packets.
 */
public final class SynapsePlayerClient implements ClientModInitializer {
    private static KeyBinding openPanelKey;

    @Override
    public void onInitializeClient() {
        openPanelKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.synapseplayer.open_gui",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_K,
                "category.synapseplayer"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openPanelKey.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    openControlScreen(client);
                }
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(SynapsePackets.S2C_SYNC_STATE, (client, handler, buf, responseSender) -> {
            String rawJson = buf.readString(65536);
            client.execute(() -> {
                ClientGuiState.applySyncJson(rawJson);
                if (client.currentScreen instanceof SynapseControlScreen screen) {
                    screen.onServerStateUpdated();
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(SynapsePackets.S2C_TOAST, (client, handler, buf, responseSender) -> {
            String rawJson = buf.readString(4096);
            client.execute(() -> ClientGuiState.applyToastJson(rawJson));
        });

        ClientPlayNetworking.registerGlobalReceiver(SynapsePackets.S2C_OPEN_GUI, (client, handler, buf, responseSender) ->
                client.execute(() -> openControlScreen(client)));
    }

    public static void openControlScreen(MinecraftClient client) {
        if (ClientPlayNetworking.canSend(SynapsePackets.C2S_REQUEST_STATE)) {
            ClientPlayNetworking.send(SynapsePackets.C2S_REQUEST_STATE, PacketByteBufs.empty());
        }
        client.setScreen(new SynapseControlScreen());
    }
}
