package dev.synapseplayer.core;

import dev.synapseplayer.brain.AgentMode;
import dev.synapseplayer.brain.OpenAiCompatibleClient;
import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.config.ConfigManager;
import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Central registry managing the lifecycle, server-tick loop, and chat routing
 * for all active {@link SynapseAgent} instances.
 */
public final class AiPlayerRegistry {
    private static final Logger LOGGER = LoggerFactory.getLogger("SynapsePlayer/Registry");
    private static final Pattern VALID_PLAYER_NAME = Pattern.compile("^[A-Za-z0-9_]{2,16}$");

    private final ConfigManager configManager;
    private final OpenAiCompatibleClient llmClient;
    private final Map<String, SynapseAgent> agentsByLowerName = new LinkedHashMap<>();

    public AiPlayerRegistry(ConfigManager configManager, OpenAiCompatibleClient llmClient) {
        this.configManager = configManager;
        this.llmClient = llmClient;
    }

    public record SpawnResult(boolean success, String message, SynapseAgent agent) {
    }

    public SpawnResult spawnAgent(
            MinecraftServer server,
            ServerLevel level,
            String rawName,
            Vec3 spawnPos,
            float yaw,
            float pitch,
            AgentMode mode,
            String customPersona
    ) {
        if (rawName == null || !VALID_PLAYER_NAME.matcher(rawName).matches()) {
            return new SpawnResult(false, "玩家名称需为 2-16 位英文字母、数字或下划线 (A-Z, 0-9, _)。", null);
        }
        String key = rawName.toLowerCase(Locale.ROOT);
        if (agentsByLowerName.containsKey(key)) {
            return new SpawnResult(false, "AI玩家 '" + rawName + "' 已经存在。", null);
        }
        if (server.getPlayerList().getPlayerByName(rawName) != null) {
            return new SpawnResult(false, "服务器上已有同名玩家 '" + rawName + "'。", null);
        }
        int limit = configManager.get().maxActiveAgents;
        if (agentsByLowerName.size() >= limit) {
            return new SpawnResult(false, "已达到最大同时在线 AI 玩家上限 (" + limit + ")。", null);
        }

        SynapseServerPlayer aiPlayer = SynapseServerPlayer.spawn(
                server, level, rawName, spawnPos, yaw, pitch, GameType.SURVIVAL
        );
        SynapseAgent agent = new SynapseAgent(aiPlayer, configManager, llmClient, mode, customPersona);
        aiPlayer.bindAgent(agent, () -> agentsByLowerName.remove(key));
        agentsByLowerName.put(key, agent);

        return new SpawnResult(true, "已召唤 AI 玩家 " + rawName + " (模式: " + mode.id() + ")。", agent);
    }

    public boolean removeAgent(String name) {
        if (name == null) return false;
        SynapseAgent removed = agentsByLowerName.remove(name.toLowerCase(Locale.ROOT));
        if (removed == null) {
            return false;
        }
        removed.cancelActiveSkill("Removed by command");
        removed.getPlayer().despawnCleanly();
        return true;
    }

    public SynapseAgent getAgent(String name) {
        if (name == null) return null;
        return agentsByLowerName.get(name.toLowerCase(Locale.ROOT));
    }

    public Collection<SynapseAgent> getAllAgents() {
        return Collections.unmodifiableCollection(agentsByLowerName.values());
    }

    public List<String> getAgentNames() {
        List<String> names = new ArrayList<>(agentsByLowerName.size());
        for (SynapseAgent agent : agentsByLowerName.values()) {
            names.add(agent.getPlayer().getScoreboardName());
        }
        return names;
    }

    /** Cleans up any removed AI agents on END server tick (per-tick AI logic runs inside SynapseServerPlayer.tick). */
    public void tickAll() {
        if (agentsByLowerName.isEmpty()) {
            return;
        }
        List<String> toClean = null;
        for (Map.Entry<String, SynapseAgent> entry : new ArrayList<>(agentsByLowerName.entrySet())) {
            if (entry.getValue().getPlayer().isRemoved()) {
                if (toClean == null) toClean = new ArrayList<>();
                toClean.add(entry.getKey());
            }
        }
        if (toClean != null) {
            for (String k : toClean) {
                agentsByLowerName.remove(k);
            }
        }
    }

    /**
     * Routes a human player's chat message to matching AI players:
     * <ul>
     *   <li>Direct {@code @Name} or name mention routes to the named AI player(s)</li>
     *   <li>{@code @all} routes to every active AI player</li>
     *   <li>If only ONE AI player is active and within 48 blocks, natural chat addresses them directly</li>
     * </ul>
     */
    public void handleHumanChat(ServerPlayer sender, String message) {
        if (sender == null || sender instanceof SynapseServerPlayer || message == null || message.isBlank()) {
            return;
        }
        if (!configManager.get().enableChatMentions || agentsByLowerName.isEmpty()) {
            return;
        }

        String lowerMsg = message.toLowerCase(Locale.ROOT);
        boolean broadcastAll = lowerMsg.contains("@all") || lowerMsg.contains("@所有人");
        List<SynapseAgent> recipients = new ArrayList<>();

        for (SynapseAgent agent : agentsByLowerName.values()) {
            String aiNameLower = agent.getPlayer().getScoreboardName().toLowerCase(Locale.ROOT);
            if (broadcastAll
                    || lowerMsg.contains("@" + aiNameLower)
                    || containsStandaloneMention(lowerMsg, aiNameLower)) {
                recipients.add(agent);
            }
        }

        // Single nearby AI convenience: talking naturally near your solo AI teammate wakes them up
        if (recipients.isEmpty() && agentsByLowerName.size() == 1) {
            SynapseAgent solo = agentsByLowerName.values().iterator().next();
            if (solo.getPlayer().serverLevel() == sender.serverLevel()
                    && solo.getPlayer().distanceToSqr(sender) <= 48.0 * 48.0) {
                recipients.add(solo);
            }
        }

        for (SynapseAgent target : recipients) {
            target.receivePlayerMessage(sender.getScoreboardName(), message);
        }
    }

    private static boolean containsStandaloneMention(String lowerText, String lowerName) {
        int idx = lowerText.indexOf(lowerName);
        if (idx < 0) return false;
        boolean leftOk = (idx == 0) || !Character.isLetterOrDigit(lowerText.charAt(idx - 1));
        int end = idx + lowerName.length();
        boolean rightOk = (end >= lowerText.length()) || !Character.isLetterOrDigit(lowerText.charAt(end));
        return leftOk && rightOk;
    }

    /** Cleanly removes all AI players on server shutdown. */
    public void shutdownAll() {
        for (SynapseAgent agent : new ArrayList<>(agentsByLowerName.values())) {
            try {
                agent.cancelActiveSkill("Server shutting down");
                agent.getPlayer().despawnCleanly();
            } catch (Exception e) {
                LOGGER.warn("Error cleaning up AI player on shutdown: {}", e.getMessage());
            }
        }
        agentsByLowerName.clear();
    }
}
