package dev.synapseplayer.brain;

import dev.synapseplayer.config.ConfigManager;
import dev.synapseplayer.config.ModConfig;
import dev.synapseplayer.entity.SynapseServerPlayer;
import dev.synapseplayer.perception.SensorySnapshot;
import dev.synapseplayer.perception.WorldPerceptionScanner;
import dev.synapseplayer.skills.Skill;
import dev.synapseplayer.skills.SkillFactory;
import dev.synapseplayer.skills.SkillStatus;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Dual-loop embodied AI controller owning one {@link SynapseServerPlayer}.
 * <ul>
 *   <li><b>Fast Layer (20 TPS, synchronous):</b> {@link SurvivalReflexEngine} + active {@link Skill} state machine.</li>
 *   <li><b>Slow Layer (event/interval triggered, async):</b> {@link OpenAiCompatibleClient} producing structured {@link ActionDirective}s.</li>
 * </ul>
 * All world interactions happen strictly on Minecraft's server thread; async HTTP callbacks hand off results via {@link AtomicReference}.
 */
public final class SynapseAgent {
    private static final Logger LOGGER = LoggerFactory.getLogger("SynapsePlayer/Agent");

    private final SynapseServerPlayer player;
    private final ConfigManager configManager;
    private final OpenAiCompatibleClient llmClient;
    private final SurvivalReflexEngine reflexEngine = new SurvivalReflexEngine();
    private final EpisodicMemory memory = new EpisodicMemory(16);

    private final List<String> pendingMessages = new ArrayList<>();
    private final AtomicBoolean thinkingInFlight = new AtomicBoolean(false);
    private final AtomicReference<LlmResult> completedDecision = new AtomicReference<>(null);

    private AgentMode mode;
    private String persona;
    private Skill activeSkill = null;
    private String lastOutcome = "刚加入游戏，准备就绪。";
    private String lastThought = "";
    private String lastError = "";
    private String activeReflexReason = "";

    private int ticksSinceLastThink = 0;
    private int thinkingWatchdogTicks = 0;
    private int errorBackoffTicks = 0;
    private int consecutiveErrors = 0;
    private int humanHitWakeCooldown = 0;
    private boolean urgentWake = false;
    private String wakeReason = "spawn";
    private boolean announcedApiErrorOnce = false;

    public SynapseAgent(
            SynapseServerPlayer player,
            ConfigManager configManager,
            OpenAiCompatibleClient llmClient,
            AgentMode initialMode,
            String persona
    ) {
        this.player = player;
        this.configManager = configManager;
        this.llmClient = llmClient;
        this.mode = initialMode;
        this.persona = (persona == null || persona.isBlank()) ? configManager.get().defaultPersona : persona;
        this.memory.recordEvent("Spawned into the world at ("
                + player.getBlockX() + "," + player.getBlockY() + "," + player.getBlockZ() + ").");
        this.urgentWake = (initialMode == AgentMode.AUTONOMOUS);
    }

    public SynapseServerPlayer getPlayer() {
        return player;
    }

    public ModConfig getConfig() {
        return configManager.get();
    }

    public EpisodicMemory getMemory() {
        return memory;
    }

    public AgentMode getMode() {
        return mode;
    }

    public void setMode(AgentMode mode) {
        this.mode = mode;
        memory.recordEvent("Mode switched to " + mode.id());
        if (mode == AgentMode.PASSIVE) {
            cancelActiveSkill("已切换为待机被动模式。");
        } else {
            requestImmediateThink("mode_changed:" + mode.id());
        }
    }

    public String getPersona() {
        return persona;
    }

    public void setPersona(String persona) {
        if (persona != null && !persona.isBlank()) {
            this.persona = persona.trim();
            memory.recordEvent("Persona updated.");
        }
    }

    public String getCurrentSkillDescription() {
        if (!activeReflexReason.isEmpty()) {
            return "本能: " + activeReflexReason;
        }
        return activeSkill == null ? "idle" : activeSkill.describe();
    }

    public String getLastThought() {
        return lastThought;
    }

    public String getLastOutcome() {
        return lastOutcome;
    }

    public String getLastError() {
        return lastError;
    }

    public boolean isThinking() {
        return thinkingInFlight.get();
    }

    /** Queues a player chat message or GUI/command instruction and wakes the deliberative brain immediately. */
    public void receivePlayerMessage(String speaker, String message) {
        if (message == null || message.isBlank()) {
            return;
        }
        String formatted = speaker + ": " + message.trim();
        pendingMessages.add(formatted);
        memory.recordChat(speaker, message.trim());
        errorBackoffTicks = 0;
        announcedApiErrorOnce = false;
        requestImmediateThink("player_message");
    }

    /**
     * Immediately runs a deterministic skill (e.g. triggered from a one-click GUI button) without waiting for LLM.
     */
    public void executeDirectSkill(Skill skill, String notice) {
        if (activeSkill != null) {
            activeSkill.onCancel(this);
        }
        this.activeSkill = skill;
        this.urgentWake = false;
        this.lastOutcome = notice;
        this.memory.recordEvent("Player triggered direct action: " + notice);
    }

    public void onDamaged(Entity attacker, String damageType, float amount) {
        reflexEngine.notifyAttackedBy(attacker);
        String attackerName = attacker != null ? attacker.getName().getString() : damageType;
        memory.recordEvent(String.format("Took %.1f damage from %s (hp=%.1f)", amount, attackerName, player.getHealth()));

        // If a human teammate hit the AI, gently notify the LLM so she reacts naturally in chat
        if (attacker instanceof Player human && humanHitWakeCooldown == 0) {
            humanHitWakeCooldown = 80; // at most once every 4 seconds
            pendingMessages.add("[SYSTEM] Teammate " + human.getScoreboardName()
                    + " just lightly hit you! React playfully or ask why in chat; do NOT attack them.");
            requestImmediateThink("teammate_hit");
        }
    }

    public void onPlayerDied(String deathMessage) {
        cancelActiveSkill("阵亡: " + deathMessage);
        memory.recordEvent("Died: " + deathMessage);
    }

    public void onPlayerRespawned() {
        memory.recordEvent("Respawned at (" + player.getBlockX() + "," + player.getBlockY() + "," + player.getBlockZ() + ").");
        if (mode != AgentMode.PASSIVE) {
            requestImmediateThink("respawned");
        }
    }

    public void cancelActiveSkill(String reason) {
        if (activeSkill != null) {
            activeSkill.onCancel(this);
            activeSkill = null;
        }
        lastOutcome = reason;
        player.getBodyController().clearMovement();
    }

    public void requestImmediateThink(String reason) {
        this.urgentWake = true;
        this.wakeReason = reason;
    }

    /**
     * Server-thread tick entry point (invoked inside SynapseServerPlayer.tick right before physics step).
     */
    public void tick() {
        if (player.isRemoved() || player.isDeadOrDying()) {
            return;
        }

        ticksSinceLastThink++;
        if (errorBackoffTicks > 0) {
            errorBackoffTicks--;
        }
        if (humanHitWakeCooldown > 0) {
            humanHitWakeCooldown--;
        }

        // Watchdog: guarantee thinkingInFlight can NEVER stay stuck forever
        if (thinkingInFlight.get()) {
            thinkingWatchdogTicks++;
            int maxWaitTicks = (getConfig().requestTimeoutSeconds + 15) * 20;
            if (thinkingWatchdogTicks > maxWaitTicks) {
                LOGGER.warn("[{}] LLM request watchdog reset after {} ticks", player.getScoreboardName(), thinkingWatchdogTicks);
                thinkingInFlight.set(false);
                thinkingWatchdogTicks = 0;
                lastError = "请求超时，已自动重置状态";
            }
        } else {
            thinkingWatchdogTicks = 0;
        }

        // 1. Consume any completed asynchronous LLM decision on the main thread
        LlmResult finished = completedDecision.getAndSet(null);
        if (finished != null) {
            applyLlmResult(finished);
        }

        // 2. Fast Survival Reflex Layer (20 TPS, zero LLM latency)
        SurvivalReflexEngine.ReflexDecision reflex = reflexEngine.evaluateAndAct(player);
        if (reflex.preempted()) {
            activeReflexReason = reflex.reason();
            player.getBodyController().resetMining();
            return;
        }
        activeReflexReason = "";

        // 3. Deterministic Skill Execution Layer
        if (activeSkill != null) {
            SkillStatus status = activeSkill.tick(this);
            if (status != SkillStatus.RUNNING) {
                String skillName = activeSkill.name();
                String msg = activeSkill.outcomeMessage();
                activeSkill.onCancel(this);
                activeSkill = null;

                lastOutcome = "[" + status + "] " + skillName + ": " + msg;
                memory.recordEvent(lastOutcome);

                if (mode != AgentMode.PASSIVE && !skillName.equals("idle")) {
                    requestImmediateThink("skill_" + status.name().toLowerCase());
                }
            }
        }

        // 4. Slow Deliberative LLM Trigger Check
        if (shouldTriggerDeliberation()) {
            launchDeliberationAsync();
        }
    }

    private boolean shouldTriggerDeliberation() {
        if (thinkingInFlight.get() || errorBackoffTicks > 0) {
            return false;
        }
        if (!pendingMessages.isEmpty()) {
            return true;
        }
        if (mode == AgentMode.PASSIVE) {
            return false;
        }
        if (urgentWake) {
            return ticksSinceLastThink >= 20;
        }
        return activeSkill == null && ticksSinceLastThink >= getConfig().thinkIntervalTicks;
    }

    private void launchDeliberationAsync() {
        if (!thinkingInFlight.compareAndSet(false, true)) {
            return;
        }
        thinkingWatchdogTicks = 0;

        try {
            ModConfig cfg = getConfig();
            SensorySnapshot snapshot = WorldPerceptionScanner.capture(
                    player,
                    mode.id(),
                    cfg.perceptionBlockRadius,
                    cfg.perceptionEntityRadius,
                    getCurrentSkillDescription(),
                    lastOutcome
            );

            List<String> messagesBatch = new ArrayList<>(pendingMessages);
            pendingMessages.clear();

            String trigger = messagesBatch.isEmpty() ? wakeReason : "player_chat";
            urgentWake = false;
            ticksSinceLastThink = 0;

            String systemPrompt = PromptBuilder.buildSystemPrompt(player.getScoreboardName(), persona, mode, cfg);
            String userPrompt = PromptBuilder.buildUserPrompt(snapshot, memory, messagesBatch, trigger);

            llmClient.requestDecision(cfg, systemPrompt, userPrompt)
                    .whenComplete((result, err) -> {
                        if (err != null) {
                            completedDecision.set(LlmResult.failure("异步异常: " + err.getMessage(), 0));
                        } else {
                            completedDecision.set(result);
                        }
                        thinkingInFlight.set(false);
                    });
        } catch (Throwable t) {
            LOGGER.error("[{}] Failed to launch LLM deliberation", player.getScoreboardName(), t);
            thinkingInFlight.set(false);
            completedDecision.set(LlmResult.failure("启动思考失败: " + t.getMessage(), 0));
        }
    }

    private void applyLlmResult(LlmResult result) {
        if (!result.success() || result.directive() == null) {
            consecutiveErrors++;
            lastError = result.errorMessage();
            errorBackoffTicks = Math.min(600, 80 * (1 << Math.min(3, consecutiveErrors - 1)));
            LOGGER.warn("[{}] LLM error ({}x, backoff={}t): {}",
                    player.getScoreboardName(), consecutiveErrors, errorBackoffTicks, lastError);
            if (!announcedApiErrorOnce) {
                announcedApiErrorOnce = true;
                player.sayInChat("⚠ AI调用失败: " + trimForChat(lastError) + " (按 K 打开面板检查配置)");
            }
            return;
        }

        consecutiveErrors = 0;
        announcedApiErrorOnce = false;
        lastError = "";

        ActionDirective directive = result.directive();
        lastThought = directive.thought();
        if (!lastThought.isEmpty()) {
            memory.recordThought(lastThought);
        }

        if (directive.hasSay()) {
            player.sayInChat(directive.say());
            memory.recordSelfReply(directive.say());
        }

        LOGGER.info("[{}] ({}ms) action={} args={} thought={}",
                player.getScoreboardName(), result.latencyMs(), directive.action(), directive.args(), directive.thought());

        if (activeSkill != null) {
            activeSkill.onCancel(this);
            activeSkill = null;
        }

        if ("stop".equals(directive.action())) {
            lastOutcome = "已停止当前行动。";
            return;
        }

        activeSkill = SkillFactory.fromDirective(directive, player);
    }

    private static String trimForChat(String text) {
        if (text == null) return "";
        String clean = text.replace('\n', ' ').trim();
        return clean.length() > 110 ? clean.substring(0, 107) + "..." : clean;
    }
}
