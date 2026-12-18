package dev.synapseplayer.entity;

import com.mojang.authlib.GameProfile;
import dev.synapseplayer.brain.SynapseAgent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/**
 * Genuine server-side {@link ServerPlayer} representing an AI player inside Minecraft (Forge 1.20.1).
 * <p>
 * Appears in the tab player list, carries a real 36-slot inventory + armor, obeys survival health/hunger/physics,
 * interacts with blocks/mobs/items natively, and communicates over server chat.
 */
public final class SynapseServerPlayer extends ServerPlayer {
    private static final Logger LOGGER = LoggerFactory.getLogger("SynapsePlayer/Entity");

    private final AiBodyController bodyController;
    private VirtualClientConnection virtualConnection;
    private SynapseAgent owningAgent;
    private int respawnCountdownTicks = -1;
    private Runnable onExternalDisconnectCallback;

    private SynapseServerPlayer(MinecraftServer server, ServerLevel level, GameProfile profile) {
        super(server, level, profile);
        this.bodyController = new AiBodyController(this);
    }

    /**
     * Spawns and registers a new {@link SynapseServerPlayer} into the server's {@code PlayerList}.
     */
    public static SynapseServerPlayer spawn(
            MinecraftServer server,
            ServerLevel level,
            String playerName,
            Vec3 spawnPos,
            float yaw,
            float pitch,
            GameType gameMode
    ) {
        UUID offlineUuid = UUIDUtil.createOfflinePlayerUUID("SynapseAI_" + playerName);
        GameProfile profile = new GameProfile(offlineUuid, playerName);

        SynapseServerPlayer aiPlayer = new SynapseServerPlayer(server, level, profile);
        VirtualClientConnection connection = new VirtualClientConnection();

        // Register through vanilla/Forge PlayerList so tab list, entity tracking, chunk loading,
        // scoreboards, and command selectors (@a) all recognize this AI as a real player.
        server.getPlayerList().placeNewPlayer(connection, aiPlayer);

        // Swap out the vanilla keep-alive network handler for our virtual handler
        VirtualPlayNetworkHandler virtualHandler = new VirtualPlayNetworkHandler(server, connection, aiPlayer);
        aiPlayer.virtualConnection = connection;
        aiPlayer.connection = virtualHandler;
        connection.setListener(virtualHandler);

        aiPlayer.setGameMode(gameMode);
        aiPlayer.teleportTo(level, spawnPos.x, spawnPos.y, spawnPos.z, yaw, pitch);
        aiPlayer.setYHeadRot(yaw);
        aiPlayer.setYBodyRot(yaw);
        aiPlayer.setHealth(aiPlayer.getMaxHealth());
        aiPlayer.getFoodData().setFoodLevel(20);
        aiPlayer.getFoodData().setSaturation(5.0f);

        LOGGER.info("Spawned SynapseServerPlayer '{}' at ({}, {}, {}) in {}",
                playerName, (int) spawnPos.x, (int) spawnPos.y, (int) spawnPos.z,
                level.dimension().location());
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
        // 1. Standard ServerPlayer tick (interaction manager, invulnerability, container updates)
        super.tick();

        if (this.isRemoved()) {
            return;
        }

        // Handle automatic respawn after death
        if (this.isDeadOrDying()) {
            if (respawnCountdownTicks > 0) {
                respawnCountdownTicks--;
                if (respawnCountdownTicks == 0) {
                    performSelfRespawn();
                }
            }
            return;
        }

        // 2. Keep previous coordinates in sync and drive full Player/LivingEntity tick
        //    (hunger, natural regeneration, status effects, drowning air, fire ticks, attack cooldown)
        this.xo = this.getX();
        this.yo = this.getY();
        this.zo = this.getZ();
        this.doTick();

        // 3. Run AI reflex + skill + async LLM handoff right BEFORE physics so lookAt/steering apply same-tick
        if (this.owningAgent != null) {
            try {
                this.owningAgent.tick();
            } catch (Exception e) {
                LOGGER.error("Unhandled error ticking AI agent '{}'", getScoreboardName(), e);
                this.owningAgent.cancelActiveSkill("内部异常已恢复");
            }
        }

        // 4. Drive server-side movement physics, collision stepping, eating, and item pickup
        this.bodyController.tickPhysics();

        // 5. Sync virtual network handler tracking position
        if (this.connection != null) {
            this.connection.resetPosition();
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean damaged = super.hurt(source, amount);
        if (damaged && owningAgent != null) {
            Entity attacker = source.getEntity();
            owningAgent.onDamaged(attacker, source.getMsgId(), amount);
        }
        return damaged;
    }

    @Override
    public void die(DamageSource damageSource) {
        bodyController.resetMining();
        super.die(damageSource);
        respawnCountdownTicks = 60; // Auto-respawn after 3 seconds
        if (owningAgent != null) {
            owningAgent.onPlayerDied(damageSource.getLocalizedDeathMessage(this).getString());
        }
    }

    /**
     * Respawns the AI player cleanly at its bed/world spawn point without recreating the agent.
     */
    private void performSelfRespawn() {
        ServerLevel spawnLevel = server.overworld();
        BlockPos spawnPos = this.getRespawnPosition();
        if (spawnPos == null) {
            spawnPos = spawnLevel.getSharedSpawnPos();
        }
        this.dead = false;
        this.setHealth(this.getMaxHealth());
        this.getFoodData().setFoodLevel(20);
        this.getFoodData().setSaturation(5.0f);
        this.deathTime = 0;
        this.clearFire();
        this.removeAllEffects();
        this.fallDistance = 0.0f;
        this.teleportTo(spawnLevel, spawnPos.getX() + 0.5, spawnPos.getY() + 1.0, spawnPos.getZ() + 0.5, 0.0f, 0.0f);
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
        Component formatted = Component.literal("<")
                .append(Component.literal(getScoreboardName()).withStyle(ChatFormatting.AQUA))
                .append(Component.literal("> "))
                .append(Component.literal(message.trim()));
        server.getPlayerList().broadcastSystemMessage(formatted, false);
    }

    /** Disconnects and removes this AI player cleanly from the server. */
    public void despawnCleanly() {
        bodyController.resetMining();
        if (!this.isRemoved() && server.getPlayerList().getPlayer(this.getUUID()) != null) {
            server.getPlayerList().remove(this);
        }
        if (this.virtualConnection != null) {
            this.virtualConnection.disconnect(Component.literal("SynapsePlayer removed"));
        }
    }

    void handleExternalDisconnect(Component reason) {
        LOGGER.info("SynapseServerPlayer '{}' disconnected: {}", getScoreboardName(), reason.getString());
        if (onExternalDisconnectCallback != null) {
            onExternalDisconnectCallback.run();
        }
    }
}
