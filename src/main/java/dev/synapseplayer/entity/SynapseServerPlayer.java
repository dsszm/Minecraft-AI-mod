package dev.synapseplayer.entity;

import com.mojang.authlib.GameProfile;
import dev.synapseplayer.brain.SynapseAgent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Uuids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/**
 * Genuine server-side {@link ServerPlayerEntity} representing an AI player inside Minecraft.
 * <p>
 * Appears in the tab player list, carries a real 36-slot inventory + armor, obeys survival health/hunger/physics,
 * interacts with blocks/mobs/items natively, and communicates over server chat.
 */
public final class SynapseServerPlayer extends ServerPlayerEntity {
    private static final Logger LOGGER = LoggerFactory.getLogger("SynapsePlayer/Entity");

    private final AiBodyController bodyController;
    private VirtualClientConnection virtualConnection;
    private SynapseAgent owningAgent;
    private int respawnCountdownTicks = -1;
    private Runnable onExternalDisconnectCallback;

    private SynapseServerPlayer(MinecraftServer server, ServerWorld world, GameProfile profile) {
        super(server, world, profile);
        this.bodyController = new AiBodyController(this);
    }

    /**
     * Spawns and registers a new {@link SynapseServerPlayer} into the server's {@code PlayerManager}.
     */
    public static SynapseServerPlayer spawn(
            MinecraftServer server,
            ServerWorld world,
            String playerName,
            Vec3d spawnPos,
            float yaw,
            float pitch,
            GameMode gameMode
    ) {
        UUID offlineUuid = Uuids.getOfflinePlayerUuid("SynapseAI_" + playerName);
        GameProfile profile = new GameProfile(offlineUuid, playerName);

        SynapseServerPlayer aiPlayer = new SynapseServerPlayer(server, world, profile);
        VirtualClientConnection connection = new VirtualClientConnection();

        // Register through vanilla PlayerManager so tab list, entity tracking, chunk loading,
        // scoreboards, and command selectors (@a) all recognize this AI as a real player.
        server.getPlayerManager().onPlayerConnect(connection, aiPlayer);

        // Swap out the vanilla keep-alive network handler for our virtual handler
        VirtualPlayNetworkHandler virtualHandler = new VirtualPlayNetworkHandler(server, connection, aiPlayer);
        aiPlayer.virtualConnection = connection;
        aiPlayer.networkHandler = virtualHandler;
        connection.setPacketListener(virtualHandler);

        aiPlayer.changeGameMode(gameMode);
        aiPlayer.teleport(world, spawnPos.x, spawnPos.y, spawnPos.z, yaw, pitch);
        aiPlayer.setHeadYaw(yaw);
        aiPlayer.setBodyYaw(yaw);
        aiPlayer.setHealth(aiPlayer.getMaxHealth());
        aiPlayer.getHungerManager().setFoodLevel(20);
        aiPlayer.getHungerManager().setSaturationLevel(5.0f);

        LOGGER.info("Spawned SynapseServerPlayer '{}' at ({}, {}, {}) in {}",
                playerName, (int) spawnPos.x, (int) spawnPos.y, (int) spawnPos.z,
                world.getRegistryKey().getValue());
        return aiPlayer;
    }

    public AiBodyController getBodyController() {
        return bodyController;
    }

    public void bindAgent(SynapseAgent agent, Runnable onExternalDisconnect) {
        this.owningAgent = agent;
        this.onExternalDisconnectCallback = onExternalDisconnect;
    }

    public SynapseAgent getOwningAgent() {
        return owningAgent;
    }

    @Override
    public void tick() {
        // 1. Standard ServerPlayerEntity tick (interaction manager, invulnerability, screen updates)
        super.tick();

        if (this.isRemoved()) {
            return;
        }

        // Handle automatic respawn after death
        if (this.isDead()) {
            if (respawnCountdownTicks > 0) {
                respawnCountdownTicks--;
                if (respawnCountdownTicks == 0) {
                    performSelfRespawn();
                }
            }
            return;
        }

        // 2. Keep previous coordinates in sync and drive full PlayerEntity/LivingEntity tick
        //    (hunger, natural regeneration, status effects, drowning air, fire ticks, attack cooldown)
        this.prevX = this.getX();
        this.prevY = this.getY();
        this.prevZ = this.getZ();
        this.playerTick();

        // 3. Run AI reflex + skill + async LLM handoff right BEFORE physics so lookAt/steering apply same-tick
        if (this.owningAgent != null) {
            try {
                this.owningAgent.tick();
            } catch (Exception e) {
                LOGGER.error("Unhandled error ticking AI agent '{}'", getEntityName(), e);
                this.owningAgent.cancelActiveSkill("内部异常已恢复");
            }
        }

        // 4. Drive server-side movement physics, collision stepping, eating, and item pickup
        this.bodyController.tickPhysics();

        // 5. Sync virtual network handler tracking position
        if (this.networkHandler != null) {
            this.networkHandler.syncWithPlayerPosition();
        }
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        boolean damaged = super.damage(source, amount);
        if (damaged && owningAgent != null) {
            Entity attacker = source.getAttacker();
            owningAgent.onDamaged(attacker, source.getName(), amount);
        }
        return damaged;
    }

    @Override
    public void onDeath(DamageSource damageSource) {
        bodyController.resetMining();
        super.onDeath(damageSource);
        respawnCountdownTicks = 60; // Auto-respawn after 3 seconds
        if (owningAgent != null) {
            owningAgent.onPlayerDied(damageSource.getDeathMessage(this).getString());
        }
    }

    /**
     * Respawns the AI player cleanly at its bed/world spawn point without recreating the agent.
     */
    private void performSelfRespawn() {
        ServerWorld spawnWorld = server.getOverworld();
        BlockPos spawnPos = this.getSpawnPointPosition();
        if (spawnPos == null) {
            spawnPos = spawnWorld.getSpawnPos();
        }
        this.setHealth(this.getMaxHealth());
        this.getHungerManager().setFoodLevel(20);
        this.getHungerManager().setSaturationLevel(5.0f);
        this.deathTime = 0;
        this.extinguish();
        this.clearStatusEffects();
        this.fallDistance = 0.0f;
        this.teleport(spawnWorld, spawnPos.getX() + 0.5, spawnPos.getY() + 1.0, spawnPos.getZ() + 0.5, 0.0f, 0.0f);
        this.respawnCountdownTicks = -1;
        if (owningAgent != null) {
            owningAgent.onPlayerRespawned();
        }
    }

    /** Sends a visible player-style chat message to everyone on the server. */
    public void sayInChat(String message) {
        if (message == null || message.isBlank()) {
            return;
        }
        Text formatted = Text.literal("<")
                .append(Text.literal(getEntityName()).formatted(Formatting.AQUA))
                .append(Text.literal("> "))
                .append(Text.literal(message.trim()));
        server.getPlayerManager().broadcast(formatted, false);
    }

    /** Disconnects and removes this AI player cleanly from the server. */
    public void despawnCleanly() {
        bodyController.resetMining();
        if (!this.isRemoved() && server.getPlayerManager().getPlayer(this.getUuid()) != null) {
            server.getPlayerManager().remove(this);
        }
        if (this.virtualConnection != null) {
            this.virtualConnection.disconnect(Text.literal("SynapsePlayer removed"));
        }
    }

    void handleExternalDisconnect(Text reason) {
        LOGGER.info("SynapseServerPlayer '{}' disconnected: {}", getEntityName(), reason.getString());
        if (onExternalDisconnectCallback != null) {
            onExternalDisconnectCallback.run();
        }
    }
}
