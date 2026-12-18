package dev.synapseplayer.entity;

import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.AttributeKey;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraftforge.network.NetworkConstants;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;
import java.net.SocketAddress;

/**
 * In-memory {@link Connection} backed by a Netty {@link EmbeddedChannel}.
 * Allows a server-side AI player to live inside Minecraft's {@code PlayerList}
 * without binding a real TCP socket or sending packets over the network.
 */
public final class VirtualClientConnection extends Connection {
    private static final SocketAddress VIRTUAL_ADDRESS = new InetSocketAddress("127.0.0.1", 0);

    private final EmbeddedChannel embeddedChannel;
    private volatile boolean open = true;
    private Component disconnectReason;

    public VirtualClientConnection() {
        super(PacketFlow.SERVERBOUND);
        // Registering this handler onto an EmbeddedChannel activates the channel cleanly
        // and populates Connection's internal channel reference without reflection.
        this.embeddedChannel = new EmbeddedChannel(this);
        // Populate Forge's network version attribute so NetworkHooks.getConnectionType / isVanillaConnection
        // never encounter a null version string when other Forge mods inspect this AI player's connection.
        this.embeddedChannel.attr(AttributeKey.<String>valueOf("fml:netversion")).set(NetworkConstants.NETVERSION);
    }

    @Override
    public void setProtocol(ConnectionProtocol protocol) {
        // Virtual connection does not swap Netty codec pipelines.
    }

    @Override
    public void send(Packet<?> packet) {
        // Outbound S2C packets are intentionally discarded for headless AI players.
    }

    @Override
    public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
        if (listener != null) {
            listener.onSuccess();
        }
    }

    @Override
    public void tick() {
        // No socket queues to flush.
    }

    @Override
    public boolean isConnected() {
        return open;
    }

    @Override
    public boolean isConnecting() {
        return !open;
    }

    @Override
    public boolean isMemoryConnection() {
        return true;
    }

    @Override
    public SocketAddress getRemoteAddress() {
        return VIRTUAL_ADDRESS;
    }

    @Override
    public void setReadOnly() {
        // No-op for embedded channel.
    }

    @Override
    public void disconnect(Component reason) {
        this.disconnectReason = reason;
        this.open = false;
        if (embeddedChannel.isOpen()) {
            embeddedChannel.close();
        }
    }

    @Override
    public Component getDisconnectedReason() {
        return disconnectReason;
    }

    @Override
    public void handleDisconnection() {
        // Managed explicitly by AiPlayerRegistry.
    }
}
