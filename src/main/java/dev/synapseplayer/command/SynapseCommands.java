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
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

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
            CommandDispatcher<CommandSourceStack> dispatcher,
            AiPlayerRegistry registry,
            ConfigManager configManager
    ) {
        SuggestionProvider<CommandSourceStack> activeAgentSuggestions =
                (ctx, builder) -> SharedSuggestionProvider.suggest(registry.getAgentNames(), builder);
        SuggestionProvider<CommandSourceStack> modeSuggestions =
                (ctx, builder) -> SharedSuggestionProvider.suggest(MODE_SUGGESTIONS, builder);
        SuggestionProvider<CommandSourceStack> configKeySuggestions =
                (ctx, builder) -> SharedSuggestionProvider.suggest(CONFIG_KEYS, builder);

        LiteralArgumentBuilder<CommandSourceStack> root = buildCommandTree(
                "ai", registry, configManager, activeAgentSuggestions, modeSuggestions, configKeySuggestions
        );
        LiteralArgumentBuilder<CommandSourceStack> alias = buildCommandTree(
                "synapse", registry, configManager, activeAgentSuggestions, modeSuggestions, configKeySuggestions
        );

        dispatcher.register(root);
        dispatcher.register(alias);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildCommandTree(
            String literalName,
            AiPlayerRegistry registry,
            ConfigManager configManager,
            SuggestionProvider<CommandSourceStack> activeAgentSuggestions,
            SuggestionProvider<CommandSourceStack> modeSuggestions,
            SuggestionProvider<CommandSourceStack> configKeySuggestions
    ) {
        return Commands.literal(literalName)
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> showHelp(ctx.getSource()))

                // /ai spawn <name> [mode]
                .then(Commands.literal("spawn")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> executeSpawn(
                                        ctx.getSource(), registry,
                                        StringArgumentType.getString(ctx, "name"),
                                        AgentMode.AUTONOMOUS))
                                .then(Commands.argument("mode", StringArgumentType.word())
                                        .suggests(modeSuggestions)
                                        .executes(ctx -> executeSpawn(
                                                ctx.getSource(), registry,
                                                StringArgumentType.getString(ctx, "name"),
                                                AgentMode.fromString(StringArgumentType.getString(ctx, "mode")))))))

                // /ai remove <name>
                .then(Commands.literal("remove")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .executes(ctx -> executeRemove(
                                        ctx.getSource(), registry,
                                        StringArgumentType.getString(ctx, "name")))))

                // /ai gui
                .then(Commands.literal("gui")
                        .executes(ctx -> {
                            ServerPlayer caller = ctx.getSource().getPlayer();
                            if (caller == null) {
                                ctx.getSource().sendFailure(Component.literal("只能在游戏客户端中打开图形面板。"));
                                return 0;
                            }
                            SynapsePackets.sendOpenGui(caller, registry, configManager);
                            return 1;
                        }))

                // /ai list
                .then(Commands.literal("list")
                        .executes(ctx -> executeList(ctx.getSource(), registry)))

                // /ai ask <name> <message>
                .then(Commands.literal("ask")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .then(Commands.argument("message", StringArgumentType.greedyString())
                                        .executes(ctx -> executeAsk(
                                                ctx.getSource(), registry,
                                                StringArgumentType.getString(ctx, "name"),
                                                StringArgumentType.getString(ctx, "message"))))))

                // /ai mode <name> <autonomous|assistant|passive>
                .then(Commands.literal("mode")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .then(Commands.argument("mode", StringArgumentType.word())
                                        .suggests(modeSuggestions)
                                        .executes(ctx -> executeMode(
                                                ctx.getSource(), registry,
                                                StringArgumentType.getString(ctx, "name"),
                                                StringArgumentType.getString(ctx, "mode"))))))

                // /ai persona <name> <description>
                .then(Commands.literal("persona")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .then(Commands.argument("description", StringArgumentType.greedyString())
                                        .executes(ctx -> executePersona(
                                                ctx.getSource(), registry,
                                                StringArgumentType.getString(ctx, "name"),
                                                StringArgumentType.getString(ctx, "description"))))))

                // /ai stop <name>
                .then(Commands.literal("stop")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .executes(ctx -> executeStop(
                                        ctx.getSource(), registry,
                                        StringArgumentType.getString(ctx, "name")))))

                // /ai status <name>
                .then(Commands.literal("status")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(activeAgentSuggestions)
                                .executes(ctx -> executeStatus(
                                        ctx.getSource(), registry,
                                        StringArgumentType.getString(ctx, "name")))))

                // /ai config show | reload | set <key> <value>
                .then(Commands.literal("config")
                        .then(Commands.literal("show")
                                .executes(ctx -> executeConfigShow(ctx.getSource(), configManager)))
                        .then(Commands.literal("reload")
                                .executes(ctx -> executeConfigReload(ctx.getSource(), configManager)))
                        .then(Commands.literal("set")
                                .then(Commands.argument("key", StringArgumentType.word())
                                        .suggests(configKeySuggestions)
                                        .then(Commands.argument("value", StringArgumentType.greedyString())
                                                .executes(ctx -> executeConfigSet(
                                                        ctx.getSource(), configManager,
                                                        StringArgumentType.getString(ctx, "key"),
                                                        StringArgumentType.getString(ctx, "value")))))));
    }

    private static int showHelp(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("=== SynapsePlayer (灵犀玩家) 指令指南 ===").withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.literal("按 K 键 或输入 /ai gui 打开图形化操作面板！").withStyle(ChatFormatting.GREEN), false);
        source.sendSuccess(() -> Component.literal("/ai spawn <名字> [autonomous|assistant|passive] - 召唤 AI 玩家").withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal("/ai remove <名字> - 移除 AI 玩家").withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal("/ai ask <名字> <内容> - 直接向 AI 发送指令或对话 (也可在聊天栏直接 @名字)").withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal("/ai mode <名字> <模式> | /ai persona <名字> <人设> | /ai stop <名字>").withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal("/ai list | /ai status <名字> - 查看 AI 状态与思考记录").withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal("/ai config show|reload|set <url|model|key|language|interval|tools> <值>").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int executeSpawn(CommandSourceStack source, AiPlayerRegistry registry, String name, AgentMode mode) {
        ServerLevel level = source.getLevel();
        Vec3 pos = source.getPosition();
        float yaw = 0.0f;
        float pitch = 0.0f;

        ServerPlayer caller = source.getPlayer();
        if (caller != null) {
            // Spawn 2 blocks in front of the commanding player
            Vec3 look = caller.getViewVector(1.0f);
            pos = caller.position().add(look.x * 2.0, 0.0, look.z * 2.0);
            yaw = caller.getYRot() + 180.0f;
        }

        AiPlayerRegistry.SpawnResult result = registry.spawnAgent(
                source.getServer(), level, name, pos, yaw, pitch, mode, null
        );
        if (!result.success()) {
            source.sendFailure(Component.literal(result.message()));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("✔ " + result.message()).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int executeRemove(CommandSourceStack source, AiPlayerRegistry registry, String name) {
        if (!registry.removeAgent(name)) {
            source.sendFailure(Component.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("✔ 已移除 AI 玩家 " + name).withStyle(ChatFormatting.YELLOW), true);
        return 1;
    }

    private static int executeList(CommandSourceStack source, AiPlayerRegistry registry) {
        var agents = registry.getAllAgents();
        if (agents.isEmpty()) {
            source.sendSuccess(() -> Component.literal("当前没有在线的 AI 玩家。使用 /ai spawn <名字> 召唤一个！").withStyle(ChatFormatting.GRAY), false);
            return 1;
        }
        source.sendSuccess(() -> Component.literal("=== 在线 AI 玩家 (" + agents.size() + ") ===").withStyle(ChatFormatting.AQUA), false);
        for (SynapseAgent agent : agents) {
            SynapseServerPlayer p = agent.getPlayer();
            String line = String.format("- %s [%s] HP=%.0f/20 Food=%d/20 Pos=(%d,%d,%d) Task=%s%s",
                    p.getScoreboardName(),
                    agent.getMode().id(),
                    p.getHealth(),
                    p.getFoodData().getFoodLevel(),
                    p.getBlockX(), p.getBlockY(), p.getBlockZ(),
                    agent.getCurrentSkillDescription(),
                    agent.isThinking() ? " (思考中...)" : "");
            source.sendSuccess(() -> Component.literal(line).withStyle(ChatFormatting.WHITE), false);
        }
        return agents.size();
    }

    private static int executeAsk(CommandSourceStack source, AiPlayerRegistry registry, String name, String message) {
        SynapseAgent agent = registry.getAgent(name);
        if (agent == null) {
            source.sendFailure(Component.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        String speaker = source.getTextName();
        agent.receivePlayerMessage(speaker, message);
        source.sendSuccess(() -> Component.literal("→ 已发送给 " + agent.getPlayer().getScoreboardName() + ": " + message)
                .withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static int executeMode(CommandSourceStack source, AiPlayerRegistry registry, String name, String modeStr) {
        SynapseAgent agent = registry.getAgent(name);
        if (agent == null) {
            source.sendFailure(Component.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        AgentMode newMode = AgentMode.fromString(modeStr);
        agent.setMode(newMode);
        source.sendSuccess(() -> Component.literal("✔ " + agent.getPlayer().getScoreboardName() + " 模式已切换为: " + newMode.id())
                .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int executePersona(CommandSourceStack source, AiPlayerRegistry registry, String name, String persona) {
        SynapseAgent agent = registry.getAgent(name);
        if (agent == null) {
            source.sendFailure(Component.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        agent.setPersona(persona);
        source.sendSuccess(() -> Component.literal("✔ 已更新 " + agent.getPlayer().getScoreboardName() + " 的人设。")
                .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int executeStop(CommandSourceStack source, AiPlayerRegistry registry, String name) {
        SynapseAgent agent = registry.getAgent(name);
        if (agent == null) {
            source.sendFailure(Component.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        agent.cancelActiveSkill("Stopped by " + source.getTextName());
        source.sendSuccess(() -> Component.literal("✔ 已中止 " + agent.getPlayer().getScoreboardName() + " 当前行动。")
                .withStyle(ChatFormatting.YELLOW), false);
        return 1;
    }

    private static int executeStatus(CommandSourceStack source, AiPlayerRegistry registry, String name) {
        SynapseAgent agent = registry.getAgent(name);
        if (agent == null) {
            source.sendFailure(Component.literal("未找到 AI 玩家: " + name));
            return 0;
        }
        SynapseServerPlayer p = agent.getPlayer();
        source.sendSuccess(() -> Component.literal("=== " + p.getScoreboardName() + " 状态详情 ===").withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.literal(String.format("模式: %s | 坐标: (%d, %d, %d) | 血量: %.1f/20 | 饱食: %d/20",
                agent.getMode().id(), p.getBlockX(), p.getBlockY(), p.getBlockZ(),
                p.getHealth(), p.getFoodData().getFoodLevel())), false);
        source.sendSuccess(() -> Component.literal("当前行动: " + agent.getCurrentSkillDescription()
                + (agent.isThinking() ? " [LLM推理中]" : "")), false);
        if (!agent.getLastThought().isEmpty()) {
            source.sendSuccess(() -> Component.literal("最近思考: " + agent.getLastThought()).withStyle(ChatFormatting.GRAY), false);
        }
        source.sendSuccess(() -> Component.literal("最近结果: " + agent.getLastOutcome()).withStyle(ChatFormatting.GRAY), false);
        if (!agent.getLastError().isEmpty()) {
            source.sendSuccess(() -> Component.literal("最近错误: " + agent.getLastError()).withStyle(ChatFormatting.RED), false);
        }
        return 1;
    }

    private static int executeConfigShow(CommandSourceStack source, ConfigManager configManager) {
        ModConfig cfg = configManager.get();
        source.sendSuccess(() -> Component.literal("=== SynapsePlayer 配置 ===").withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.literal("Endpoint: " + cfg.normalizedBaseUrl()), false);
        source.sendSuccess(() -> Component.literal("Model: " + cfg.model), false);
        source.sendSuccess(() -> Component.literal("API Key: " + cfg.maskedApiKey()), false);
        source.sendSuccess(() -> Component.literal("Language: " + cfg.language
                + " | ThinkInterval: " + cfg.thinkIntervalTicks + " ticks"
                + " | ToolCalling: " + cfg.useToolCalling), false);
        source.sendSuccess(() -> Component.literal("Config file: " + configManager.getConfigPath()).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int executeConfigReload(CommandSourceStack source, ConfigManager configManager) {
        ModConfig reloaded = configManager.loadOrCreate();
        source.sendSuccess(() -> Component.literal("✔ 已重新加载配置 (model=" + reloaded.model + ", url=" + reloaded.normalizedBaseUrl() + ")")
                .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int executeConfigSet(CommandSourceStack source, ConfigManager configManager, String key, String value) {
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
                    source.sendFailure(Component.literal("interval 必须是整数（单位: tick，20 tick = 1 秒）。"));
                    return 0;
                }
            }
            case "tools", "toolcalling" -> cfg.useToolCalling = Boolean.parseBoolean(value.trim());
            default -> {
                source.sendFailure(Component.literal("未知配置项 '" + key + "'。支持: url, model, key, language, interval, tools"));
                return 0;
            }
        }
        configManager.save();
        String displayValue = (k.equals("key") || k.equals("apikey")) ? cfg.maskedApiKey() : value.trim();
        source.sendSuccess(() -> Component.literal("✔ 配置已更新并保存: " + k + " = " + displayValue)
                .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }
}
