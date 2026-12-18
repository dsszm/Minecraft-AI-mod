package dev.synapseplayer.client;

import dev.synapseplayer.network.SynapsePackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

/**
 * Isolated client-only packet handlers so {@link SynapsePackets} never directly loads
 * {@code net.minecraft.client.*} classes on a dedicated Forge server.
 */
public final class ClientPacketHandler {

    private ClientPacketHandler() {
    }

    public static void handleSyncState(String rawJson) {
        ClientGuiState.applySyncJson(rawJson);
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SynapseControlScreen screen) {
            screen.onServerStateUpdated();
        }
    }

    public static void handleToast(String rawJson) {
        ClientGuiState.applyToastJson(rawJson);
    }

    public static void handleOpenGui() {
        SynapsePlayerClient.openControlScreen(Minecraft.getInstance());
    }

    public static boolean canSendToServer() {
        ClientPacketListener listener = Minecraft.getInstance().getConnection();
        return listener != null && SynapsePackets.CHANNEL.isRemotePresent(listener.getConnection());
    }
}
