package dev.synapseplayer.entity;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.NetworkState;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;
import java.net.SocketAddress;

/**
 * In-memory {@link ClientConnection} backed by a Netty {@link EmbeddedChannel}.
 * Allows a server-side AI player to live inside Minecraft's {@code PlayerManager}
 * without binding a real TCP socket or sending packets over the network.
 */
public final class VirtualClientConnection extends ClientConnection {
    private static final SocketAddress VIRTUAL_ADDRESS = new InetSocketAddress("127.0.0.1", 0);

    private final EmbeddedChannel embeddedChannel;
    private volatile boolean open = true;
    private Text disconnectReason;

    public VirtualClientConnection() {
        super(NetworkSide.SERVERBOUND);
        // Registering this handler onto an EmbeddedChannel activates the channel cleanly
        // and populates ClientConnection's internal channel reference without reflection.
        this.embeddedChannel = new EmbeddedChannel(this);
    }

    @Override
    public void setState(NetworkState state) {
        // Virtual connection does not swap Netty codec pipelines.
    }

    @Override
    public void send(Packet<?> packet) {
        // Outbound S2C packets are intentionally discarded for headless AI players.
    }

    @Override
    public void send(Packet<?> packet, @Nullable PacketCallbacks callbacks) {
        if (callbacks != null) {
            callbacks.onSuccess();
        }
    }

    @Override
    public void tick() {
        // No socket queues to flush.
    }

    @Override
    public boolean isOpen() {
        return open;
    }

    @Override
    public boolean isChannelAbsent() {
        return !open;
    }

    @Override
    public boolean isLocal() {
        return true;
    }

    @Override
    public SocketAddress getAddress() {
        return VIRTUAL_ADDRESS;
    }

    @Override
    public void disableAutoRead() {
        // No-op for embedded channel.
    }

    @Override
    public void disconnect(Text reason) {
        this.disconnectReason = reason;
        this.open = false;
        if (embeddedChannel.isOpen()) {
            embeddedChannel.close();
        }
    }

    @Override
    public Text getDisconnectReason() {
        return disconnectReason;
    }

    @Override
    public void handleDisconnection() {
        // Managed explicitly by AiPlayerRegistry.
    }
}
