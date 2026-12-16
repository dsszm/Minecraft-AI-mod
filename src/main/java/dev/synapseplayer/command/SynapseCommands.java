package dev.synapseplayer.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.synapseplayer.brain.AgentMode;
import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.config.ConfigManager;
import dev.synapseplayer.config.ModConfig;
import dev.synapseplayer.core.AiPlayerRegistry;
import dev.synapseplayer.entity.SynapseServerPlayer;
import dev.synapseplayer.network.SynapsePackets;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.Locale;

/**
 * Registers the {@code /ai} (and alias {@code /synapse}) Brigadier command tree
 * for spawning, commanding, inspecting, and configuring AI players in-game.
 */
public final class SynapseCommands {
    private static final List<String> MODE_SUGGESTIONS = List.of("autonomous", "assistant", "passive");
    private static final List<String> CONFIG_KEYS = List.of("url", "model", "key", "language", "interval", "tools");

    private SynapseCommands() {
    }

    public static void register(
            CommandDispatcher<ServerCommandSource> dispatcher,
            AiPlayerRegistry registry,
            ConfigManager configManager
    ) {
        SuggestionProvider<ServerCommandSource> activeAgentSuggestions =
                (ctx, builder) -> CommandSource.suggestMatching(registry.getAgentNames(), builder);
        SuggestionProvider<ServerCommandSource> modeSuggestions =
                (ctx, builder) -> CommandSource.suggestMatching(MODE_SUGGESTIONS, builder);
        SuggestionProvider<ServerCommandSource> configKeySuggestions =
                (ctx, builder) -> CommandSource.suggestMatching(CONFIG_KEYS, builder);

        LiteralArgumentBuilder<ServerCommandSource> root = buildCommandTree(
                "ai", registry, configManager, activeAgentSuggestions, modeSuggestions, configKeySuggestions
        );
        LiteralArgumentBuilder<ServerCommandSource> alias = buildCommandTree(
                "synapse", registry, configManager, activeAgentSuggestions, modeSuggestions, configKeySuggestions
        );

        dispatcher.register(root);
        dispatcher.register(alias);
    }

    private static LiteralArgumentBuilder<ServerCommandSource> buildCommandTree(
            String literalName,
            AiPlayerRegistry registry,
            ConfigManager configManager,
            SuggestionProvider<ServerCommandSource> activeAgentSuggestions,
            SuggestionProvider<ServerCommandSource> modeSuggestions,
            SuggestionProvider<ServerCommandSource> configKeySuggestions
    ) {
        return CommandManager.literal(literalName)
                .requires(source -> source.hasPermissionLevel(2))
                .executes(ctx -> showHelp(ctx.getSource()))

                // /ai spawn <name> [mode]
                .then(CommandManager.literal("spawn")
                        .then(CommandManager.argument("name", StringArgumentType.word())
                                .executes(ctx -> executeSpawn(
                                        ctx.getSource(), registry,
                                        StringArgumentType.getString(ctx, "name"),
                                        AgentMode.AUTONOMOUS))
                                .then(CommandManager.argument("mode", StringArgumentType.word())
                                        .suggests(modeSuggestions)
                                        .executes(ctx -> executeSpawn(
                                                ctx.getSource(), registry,
                                                StringArgumentType.getString(ctx, "name"),
                                                AgentMode.fromString(StringArgumentType.getString(ctx, "mode")))))))

                // /ai remove <name>
                .then(CommandManager.literal("remove")
                        .then(CommandManager.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .executes(ctx -> executeRemove(
                                        ctx.getSource(), registry,
                                        StringArgumentType.getString(ctx, "name")))))

                // /ai gui
                .then(CommandManager.literal("gui")
                        .executes(ctx -> {
                            ServerPlayerEntity caller = ctx.getSource().getPlayer();
                            if (caller == null) {
                                ctx.getSource().sendError(Text.literal("只能在游戏客户端中打开图形面板。"));
                                return 0;
                            }
                            SynapsePackets.sendOpenGui(caller, registry, configManager);
                            return 1;
                        }))

                // /ai list
                .then(CommandManager.literal("list")
                        .executes(ctx -> executeList(ctx.getSource(), registry)))

                // /ai ask <name> <message>
                .then(CommandManager.literal("ask")
                        .then(CommandManager.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .then(CommandManager.argument("message", StringArgumentType.greedyString())
                                        .executes(ctx -> executeAsk(
                                                ctx.getSource(), registry,
                                                StringArgumentType.getString(ctx, "name"),
                                                StringArgumentType.getString(ctx, "message"))))))

                // /ai mode <name> <autonomous|assistant|passive>
                .then(CommandManager.literal("mode")
                        .then(CommandManager.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .then(CommandManager.argument("mode", StringArgumentType.word())
                                        .suggests(modeSuggestions)
                                        .executes(ctx -> executeMode(
                                                ctx.getSource(), registry,
                                                StringArgumentType.getString(ctx, "name"),
                                                StringArgumentType.getString(ctx, "mode"))))))

                // /ai persona <name> <description>
                .then(CommandManager.literal("persona")
                        .then(CommandManager.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .then(CommandManager.argument("description", StringArgumentType.greedyString())
                                        .executes(ctx -> executePersona(
                                                ctx.getSource(), registry,
                                                StringArgumentType.getString(ctx, "name"),
                                                StringArgumentType.getString(ctx, "description"))))))

                // /ai stop <name>
                .then(CommandManager.literal("stop")
                        .then(CommandManager.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .executes(ctx -> executeStop(
                                        ctx.getSource(), registry,
                                        StringArgumentType.getString(ctx, "name")))))

                // /ai status <name>
                .then(CommandManager.literal("status")
                        .then(CommandManager.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .executes(ctx -> executeStatus(
                                        ctx.getSource(), registry,
                                        StringArgumentType.getString(ctx, "name")))))

                // /ai config show | reload | set <key> <value>
                .then(CommandManager.literal("config")
                        .then(CommandManager.literal("show")
                                .executes(ctx -> executeConfigShow(ctx.getSource(), configManager)))
                        .then(CommandManager.literal("reload")
                                .executes(ctx -> executeConfigReload(ctx.getSource(), configManager)))
                        .then(CommandManager.literal("set")
                                .then(CommandManager.argument("key", StringArgumentType.word())
                                        .suggests(configKeySuggestions)
                                        .then(CommandManager.argument("value", StringArgumentType.greedyString())
                                                .executes(ctx -> executeConfigSet(
                                                        ctx.getSource(), configManager,
                                                        StringArgumentType.getString(ctx, "key"),
                                                        StringArgumentType.getString(ctx, "value")))))));
    }

    private static int showHelp(ServerCommandSource source) {
        source.sendFeedback(() -> Text.literal("=== SynapsePlayer (灵犀玩家) 指令指南 ===").formatted(Formatting.AQUA), false);
        source.sendFeedback(() -> Text.literal("按 K 键 或输入 /ai gui 打开图形化操作面板！").formatted(Formatting.GREEN), false);
        source.sendFeedback(() -> Text.literal("/ai spawn <名字> [autonomous|assistant|passive] - 召唤 AI 玩家").formatted(Formatting.GRAY), false);
        source.sendFeedback(() -> Text.literal("/ai remove <名字> - 移除 AI 玩家").formatted(Formatting.GRAY), false);
        source.sendFeedback(() -> Text.literal("/ai ask <名字> <内容> - 直接向 AI 发送指令或对话 (也可在聊天栏直接 @名字)").formatted(Formatting.GRAY), false);
        source.sendFeedback(() -> Text.literal("/ai mode <名字> <模式> | /ai persona <名字> <人设> | /ai stop <名字>").formatted(Formatting.GRAY), false);
        source.sendFeedback(() -> Text.literal("/ai list | /ai status <名字> - 查看 AI 状态与思考记录").formatted(Formatting.GRAY), false);
        source.sendFeedback(() -> Text.literal("/ai config show|reload|set <url|model|key|language|interval|tools> <值>").formatted(Formatting.GRAY), false);
        return 1;
    }

    private static int executeSpawn(ServerCommandSource source, AiPlayerRegistry registry, String name, AgentMode mode) {
        ServerWorld world = source.getWorld();
        Vec3d pos = source.getPosition();
        float yaw = 0.0f;
        float pitch = 0.0f;

        ServerPlayerEntity caller = source.getPlayer();
        if (caller != null) {
            // Spawn 2 blocks in front of the commanding player
            Vec3d look = caller.getRotationVec(1.0f);
            pos = caller.getPos().add(look.x * 2.0, 0.0, look.z * 2.0);
            yaw = caller.getYaw() + 180.0f;
        }

        AiPlayerRegistry.SpawnResult result = registry.spawnAgent(
                source.getServer(), world, name, pos, yaw, pitch, mode, null
        );
        if (!result.success()) {
            source.sendError(Text.literal(result.message()));
            return 0;
        }
        source.sendFeedback(() -> Text.literal("✔ " + result.message()).formatted(Formatting.GREEN), true);
        return 1;
    }

    private static int executeRemove(ServerCommandSource source, AiPlayerRegistry registry, String name) {
        if (!registry.removeAgent(name)) {
            source.sendError(Text.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        source.sendFeedback(() -> Text.literal("✔ 已移除 AI 玩家 " + name).formatted(Formatting.YELLOW), true);
        return 1;
    }

    private static int executeList(ServerCommandSource source, AiPlayerRegistry registry) {
        var agents = registry.getAllAgents();
        if (agents.isEmpty()) {
            source.sendFeedback(() -> Text.literal("当前没有在线的 AI 玩家。使用 /ai spawn <名字> 召唤一个！").formatted(Formatting.GRAY), false);
            return 1;
        }
        source.sendFeedback(() -> Text.literal("=== 在线 AI 玩家 (" + agents.size() + ") ===").formatted(Formatting.AQUA), false);
        for (SynapseAgent agent : agents) {
            SynapseServerPlayer p = agent.getPlayer();
            String line = String.format("- %s [%s] HP=%.0f/20 Food=%d/20 Pos=(%d,%d,%d) Task=%s%s",
                    p.getEntityName(),
                    agent.getMode().id(),
                    p.getHealth(),
                    p.getHungerManager().getFoodLevel(),
                    p.getBlockX(), p.getBlockY(), p.getBlockZ(),
                    agent.getCurrentSkillDescription(),
                    agent.isThinking() ? " (思考中...)" : "");
            source.sendFeedback(() -> Text.literal(line).formatted(Formatting.WHITE), false);
        }
        return agents.size();
    }

    private static int executeAsk(ServerCommandSource source, AiPlayerRegistry registry, String name, String message) {
        SynapseAgent agent = registry.getAgent(name);
        if (agent == null) {
            source.sendError(Text.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        String speaker = source.getName();
        agent.receivePlayerMessage(speaker, message);
        source.sendFeedback(() -> Text.literal("→ 已发送给 " + agent.getPlayer().getEntityName() + ": " + message)
                .formatted(Formatting.AQUA), false);
        return 1;
    }

    private static int executeMode(ServerCommandSource source, AiPlayerRegistry registry, String name, String modeStr) {
        SynapseAgent agent = registry.getAgent(name);
        if (agent == null) {
            source.sendError(Text.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        AgentMode newMode = AgentMode.fromString(modeStr);
        agent.setMode(newMode);
        source.sendFeedback(() -> Text.literal("✔ " + agent.getPlayer().getEntityName() + " 模式已切换为: " + newMode.id())
                .formatted(Formatting.GREEN), false);
        return 1;
    }

    private static int executePersona(ServerCommandSource source, AiPlayerRegistry registry, String name, String persona) {
        SynapseAgent agent = registry.getAgent(name);
        if (agent == null) {
            source.sendError(Text.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        agent.setPersona(persona);
        source.sendFeedback(() -> Text.literal("✔ 已更新 " + agent.getPlayer().getEntityName() + " 的人设。")
                .formatted(Formatting.GREEN), false);
        return 1;
    }

    private static int executeStop(ServerCommandSource source, AiPlayerRegistry registry, String name) {
        SynapseAgent agent = registry.getAgent(name);
        if (agent == null) {
            source.sendError(Text.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        agent.cancelActiveSkill("Stopped by " + source.getName());
        source.sendFeedback(() -> Text.literal("✔ 已中止 " + agent.getPlayer().getEntityName() + " 当前行动。")
                .formatted(Formatting.YELLOW), false);
        return 1;
    }

    private static int executeStatus(ServerCommandSource source, AiPlayerRegistry registry, String name) {
        SynapseAgent agent = registry.getAgent(name);
        if (agent == null) {
            source.sendError(Text.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        SynapseServerPlayer p = agent.getPlayer();
        source.sendFeedback(() -> Text.literal("=== " + p.getEntityName() + " 状态详情 ===").formatted(Formatting.AQUA), false);
        source.sendFeedback(() -> Text.literal(String.format("模式: %s | 坐标: (%d, %d, %d) | 血量: %.1f/20 | 饱食: %d/20",
                agent.getMode().id(), p.getBlockX(), p.getBlockY(), p.getBlockZ(),
                p.getHealth(), p.getHungerManager().getFoodLevel())), false);
        source.sendFeedback(() -> Text.literal("当前行动: " + agent.getCurrentSkillDescription()
                + (agent.isThinking() ? " [LLM推理中]" : "")), false);
        if (!agent.getLastThought().isEmpty()) {
            source.sendFeedback(() -> Text.literal("最近思考: " + agent.getLastThought()).formatted(Formatting.GRAY), false);
        }
        source.sendFeedback(() -> Text.literal("最近结果: " + agent.getLastOutcome()).formatted(Formatting.GRAY), false);
        if (!agent.getLastError().isEmpty()) {
            source.sendFeedback(() -> Text.literal("最近错误: " + agent.getLastError()).formatted(Formatting.RED), false);
        }
        return 1;
    }

    private static int executeConfigShow(ServerCommandSource source, ConfigManager configManager) {
        ModConfig cfg = configManager.get();
        source.sendFeedback(() -> Text.literal("=== SynapsePlayer 配置 ===").formatted(Formatting.AQUA), false);
        source.sendFeedback(() -> Text.literal("Endpoint: " + cfg.normalizedBaseUrl()), false);
        source.sendFeedback(() -> Text.literal("Model: " + cfg.model), false);
        source.sendFeedback(() -> Text.literal("API Key: " + cfg.maskedApiKey()), false);
        source.sendFeedback(() -> Text.literal("Language: " + cfg.language
                + " | ThinkInterval: " + cfg.thinkIntervalTicks + " ticks"
                + " | ToolCalling: " + cfg.useToolCalling), false);
        source.sendFeedback(() -> Text.literal("Config file: " + configManager.getConfigPath()).formatted(Formatting.GRAY), false);
        return 1;
    }

    private static int executeConfigReload(ServerCommandSource source, ConfigManager configManager) {
        ModConfig reloaded = configManager.loadOrCreate();
        source.sendFeedback(() -> Text.literal("✔ 已重新加载配置 (model=" + reloaded.model + ", url=" + reloaded.normalizedBaseUrl() + ")")
                .formatted(Formatting.GREEN), false);
        return 1;
    }

    private static int executeConfigSet(ServerCommandSource source, ConfigManager configManager, String key, String value) {
        ModConfig cfg = configManager.get();
        String k = key.toLowerCase(Locale.ROOT);
        switch (k) {
            case "url", "baseurl", "endpoint" -> cfg.apiBaseUrl = value.trim();
            case "model" -> cfg.model = value.trim();
            case "key", "apikey" -> cfg.apiKey = value.trim();
            case "language", "lang" -> cfg.language = value.trim();
            case "interval" -> {
                try {
                    cfg.thinkIntervalTicks = Integer.parseInt(value.trim());
                } catch (NumberFormatException e) {
                    source.sendError(Text.literal("interval 必须是整数（单位: tick，20 tick = 1 秒）。"));
                    return 0;
                }
            }
            case "tools", "toolcalling" -> cfg.useToolCalling = Boolean.parseBoolean(value.trim());
            default -> {
                source.sendError(Text.literal("未知配置项 '" + key + "'。支持: url, model, key, language, interval, tools"));
                return 0;
            }
        }
        configManager.save();
        String displayValue = (k.equals("key") || k.equals("apikey")) ? cfg.maskedApiKey() : value.trim();
        source.sendFeedback(() -> Text.literal("✔ 配置已更新并保存: " + k + " = " + displayValue)
                .formatted(Formatting.GREEN), false);
        return 1;
    }
}
