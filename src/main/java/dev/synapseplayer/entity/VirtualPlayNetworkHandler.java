package dev.synapseplayer.entity;

import net.minecraft.network.ClientConnection;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Virtual {@link ServerPlayNetworkHandler} replacing the default socket-based handler
 * for {@link SynapseServerPlayer}.
 * <p>
 * Prevents keep-alive timeout kicks, discards outbound packets cleanly, and applies
 * server-initiated teleports immediately.
 */
public final class VirtualPlayNetworkHandler extends ServerPlayNetworkHandler {
    private final SynapseServerPlayer aiPlayer;

    public VirtualPlayNetworkHandler(
            MinecraftServer server,
            ClientConnection connection,
            SynapseServerPlayer player
    ) {
        super(server, connection, player);
        this.aiPlayer = player;
    }

    @Override
    public void tick() {
        // Sync server tracking coordinates without triggering keep-alive disconnect timeouts.
        syncWithPlayerPosition();
    }

    @Override
    public void sendPacket(Packet<?> packet) {
        // Headless AI player does not render a remote client screen.
    }

    @Override
    public void sendPacket(Packet<?> packet, @Nullable PacketCallbacks callbacks) {
        if (callbacks != null) {
            callbacks.onSuccess();
        }
    }

    @Override
    public void requestTeleport(double x, double y, double z, float yaw, float pitch, Set<PositionFlag> flags) {
        double targetX = flags.contains(PositionFlag.X) ? aiPlayer.getX() + x : x;
        double targetY = flags.contains(PositionFlag.Y) ? aiPlayer.getY() + y : y;
        double targetZ = flags.contains(PositionFlag.Z) ? aiPlayer.getZ() + z : z;
        float targetYaw = flags.contains(PositionFlag.Y_ROT) ? aiPlayer.getYaw() + yaw : yaw;
        float targetPitch = flags.contains(PositionFlag.X_ROT) ? aiPlayer.getPitch() + pitch : pitch;

        aiPlayer.refreshPositionAndAngles(targetX, targetY, targetZ, targetYaw, targetPitch);
        aiPlayer.setHeadYaw(targetYaw);
        aiPlayer.setBodyYaw(targetYaw);
        syncWithPlayerPosition();
    }

    @Override
    public void disconnect(Text reason) {
        aiPlayer.handleExternalDisconnect(reason);
    }
}
