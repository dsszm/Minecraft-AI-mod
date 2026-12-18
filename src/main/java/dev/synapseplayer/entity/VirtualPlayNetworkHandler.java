package dev.synapseplayer.entity;

import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.RelativeMovement;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Virtual {@link ServerGamePacketListenerImpl} replacing the default socket-based handler
 * for {@link SynapseServerPlayer}.
 * <p>
 * Prevents keep-alive timeout kicks, discards outbound packets cleanly, and applies
 * server-initiated teleports immediately.
 */
public final class VirtualPlayNetworkHandler extends ServerGamePacketListenerImpl {
    private final SynapseServerPlayer aiPlayer;

    public VirtualPlayNetworkHandler(
            MinecraftServer server,
            Connection connection,
            SynapseServerPlayer player
    ) {
        super(server, connection, player);
        this.aiPlayer = player;
    }

    @Override
    public void tick() {
        // Sync server tracking coordinates without triggering keep-alive disconnect timeouts.
        resetPosition();
    }

    @Override
    public void send(Packet<?> packet) {
        // Headless AI player does not render a remote client screen.
    }

    @Override
    public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
        if (listener != null) {
            listener.onSuccess();
        }
    }

    @Override
    public void teleport(double x, double y, double z, float yaw, float pitch, Set<RelativeMovement> flags) {
        double targetX = flags.contains(RelativeMovement.X) ? aiPlayer.getX() + x : x;
        double targetY = flags.contains(RelativeMovement.Y) ? aiPlayer.getY() + y : y;
        double targetZ = flags.contains(RelativeMovement.Z) ? aiPlayer.getZ() + z : z;
        float targetYaw = flags.contains(RelativeMovement.Y_ROT) ? aiPlayer.getYRot() + yaw : yaw;
        float targetPitch = flags.contains(RelativeMovement.X_ROT) ? aiPlayer.getXRot() + pitch : pitch;

        aiPlayer.absMoveTo(targetX, targetY, targetZ, targetYaw, targetPitch);
        aiPlayer.setYHeadRot(targetYaw);
        aiPlayer.setYBodyRot(targetYaw);
        resetPosition();
    }

    @Override
    public void disconnect(Component reason) {
        aiPlayer.handleExternalDisconnect(reason);
    }
}
