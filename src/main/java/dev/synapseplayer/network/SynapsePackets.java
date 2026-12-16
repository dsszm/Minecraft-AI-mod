package dev.synapseplayer.network;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.synapseplayer.SynapsePlayerMod;
import dev.synapseplayer.brain.AgentMode;
import dev.synapseplayer.brain.OpenAiCompatibleClient;
import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.config.ConfigManager;
import dev.synapseplayer.config.ModConfig;
import dev.synapseplayer.core.AiPlayerRegistry;
import dev.synapseplayer.entity.SynapseServerPlayer;
import dev.synapseplayer.skills.BuildShelterSkill;
import dev.synapseplayer.skills.FollowPlayerSkill;
import dev.synapseplayer.skills.GatherBlockSkill;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/**
 * Common packet identifiers and server-side packet receivers bridging the in-game client GUI
 * with the server-side {@link AiPlayerRegistry}, {@link ConfigManager}, and {@link OpenAiCompatibleClient}.
 */
public final class SynapsePackets {
    private static final Gson GSON = new Gson();

    public static final Identifier S2C_SYNC_STATE = new Identifier(SynapsePlayerMod.MOD_ID, "sync_state");
    public static final Identifier S2C_TOAST = new Identifier(SynapsePlayerMod.MOD_ID, "toast");
    public static final Identifier S2C_OPEN_GUI = new Identifier(SynapsePlayerMod.MOD_ID, "open_gui");

    public static final Identifier C2S_REQUEST_STATE = new Identifier(SynapsePlayerMod.MOD_ID, "request_state");
    public static final Identifier C2S_AGENT_ACTION = new Identifier(SynapsePlayerMod.MOD_ID, "agent_action");
    public static final Identifier C2S_UPDATE_CONFIG = new Identifier(SynapsePlayerMod.MOD_ID, "update_config");
    public static final Identifier C2S_TEST_API = new Identifier(SynapsePlayerMod.MOD_ID, "test_api");

    private SynapsePackets() {
    }

    public static void registerServerReceivers(
            AiPlayerRegistry registry,
            ConfigManager configManager,
            OpenAiCompatibleClient llmClient
    ) {
        // 1. Client requests full GUI state sync
        ServerPlayNetworking.registerGlobalReceiver(C2S_REQUEST_STATE, (server, player, handler, buf, responseSender) ->
                server.execute(() -> sendStateSync(player, registry, configManager)));

        // 2. Client triggers an AI player action from the GUI
        ServerPlayNetworking.registerGlobalReceiver(C2S_AGENT_ACTION, (server, player, handler, buf, responseSender) -> {
            String rawJson = buf.readString(32767);
            server.execute(() -> handleAgentAction(server, player, rawJson, registry, configManager));
        });

        // 3. Client updates LLM configuration from the GUI
        ServerPlayNetworking.registerGlobalReceiver(C2S_UPDATE_CONFIG, (server, player, handler, buf, responseSender) -> {
            String rawJson = buf.readString(32767);
            server.execute(() -> handleConfigUpdate(server, player, rawJson, registry, configManager));
        });

        // 4. Client runs a live API connectivity test from the GUI
        ServerPlayNetworking.registerGlobalReceiver(C2S_TEST_API, (server, player, handler, buf, responseSender) -> {
            String rawJson = buf.readString(32767);
            server.execute(() -> handleTestApi(server, player, rawJson, configManager, llmClient));
        });
    }

    public static void sendOpenGui(ServerPlayerEntity player, AiPlayerRegistry registry, ConfigManager configManager) {
        sendStateSync(player, registry, configManager);
        ServerPlayNetworking.send(player, S2C_OPEN_GUI, PacketByteBufs.empty());
    }

    public static void sendStateSync(
            ServerPlayerEntity player,
            AiPlayerRegistry registry,
            ConfigManager configManager
    ) {
        JsonObject root = new JsonObject();

        // Active agents array
        JsonArray agentsArr = new JsonArray();
        for (SynapseAgent agent : registry.getAllAgents()) {
            SynapseServerPlayer p = agent.getPlayer();
            JsonObject a = new JsonObject();
            a.addProperty("name", p.getEntityName());
            a.addProperty("mode", agent.getMode().id());
            a.addProperty("hp", Math.round(p.getHealth() * 10.0) / 10.0);
            a.addProperty("maxHp", Math.round(p.getMaxHealth() * 10.0) / 10.0);
            a.addProperty("food", p.getHungerManager().getFoodLevel());
            a.addProperty("x", p.getBlockX());
            a.addProperty("y", p.getBlockY());
            a.addProperty("z", p.getBlockZ());
            a.addProperty("task", agent.getCurrentSkillDescription());
            a.addProperty("thinking", agent.isThinking());
            a.addProperty("lastThought", agent.getLastThought());
            a.addProperty("lastOutcome", agent.getLastOutcome());
            a.addProperty("lastError", agent.getLastError());
            a.addProperty("persona", agent.getPersona());
            agentsArr.add(a);
        }
        root.add("agents", agentsArr);

        // Config summary (never sends raw secret API key back over the wire)
        ModConfig cfg = configManager.get();
        JsonObject cfgObj = new JsonObject();
        cfgObj.addProperty("apiBaseUrl", cfg.normalizedBaseUrl());
        cfgObj.addProperty("model", cfg.model);
        cfgObj.addProperty("hasApiKey", !cfg.resolveApiKey().isEmpty());
        cfgObj.addProperty("maskedApiKey", cfg.maskedApiKey());
        cfgObj.addProperty("language", cfg.language);
        cfgObj.addProperty("thinkIntervalTicks", cfg.thinkIntervalTicks);
        cfgObj.addProperty("useToolCalling", cfg.useToolCalling);
        cfgObj.addProperty("defaultPersona", cfg.defaultPersona);
        root.add("config", cfgObj);

        PacketByteBuf out = PacketByteBufs.create();
        out.writeString(GSON.toJson(root), 65536);
        ServerPlayNetworking.send(player, S2C_SYNC_STATE, out);
    }

    public static void sendToast(ServerPlayerEntity player, boolean success, String message) {
        JsonObject obj = new JsonObject();
        obj.addProperty("success", success);
        obj.addProperty("message", message == null ? "" : message);
        PacketByteBuf out = PacketByteBufs.create();
        out.writeString(GSON.toJson(obj), 4096);
        ServerPlayNetworking.send(player, S2C_TOAST, out);
    }

    private static boolean hasManagePermission(MinecraftServer server, ServerPlayerEntity player) {
        return server.isSingleplayer() || player.hasPermissionLevel(2);
    }

    private static void handleAgentAction(
            MinecraftServer server,
            ServerPlayerEntity sender,
            String rawJson,
            AiPlayerRegistry registry,
            ConfigManager configManager
    ) {
        if (!hasManagePermission(server, sender)) {
            sendToast(sender, false, "需要管理员权限 (OP 等级 2) 才能操作 AI 玩家。");
            return;
        }
        JsonObject req;
        try {
            req = JsonParser.parseString(rawJson).getAsJsonObject();
        } catch (Exception e) {
            sendToast(sender, false, "无效的操作数据包。");
            return;
        }

        String op = str(req, "op");
        String name = str(req, "name");

        switch (op) {
            case "spawn" -> {
                AgentMode mode = AgentMode.fromString(str(req, "mode"));
                Vec3d look = sender.getRotationVec(1.0f);
                Vec3d pos = sender.getPos().add(look.x * 2.0, 0.0, look.z * 2.0);
                var result = registry.spawnAgent(
                        server, sender.getServerWorld(), name, pos, sender.getYaw() + 180.0f, 0.0f, mode, null
                );
                sendToast(sender, result.success(), result.message());
            }
            case "remove" -> {
                boolean removed = registry.removeAgent(name);
                sendToast(sender, removed, removed ? "已移除 AI 玩家 " + name : "未找到 AI 玩家 " + name);
            }
            case "ask" -> {
                SynapseAgent agent = registry.getAgent(name);
                String msg = str(req, "message");
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else if (msg.isBlank()) {
                    sendToast(sender, false, "请输入指令或对话内容。");
                } else {
                    agent.receivePlayerMessage(sender.getEntityName(), msg);
                    sendToast(sender, true, "已发送给 " + agent.getPlayer().getEntityName() + "，正在思考...");
                }
            }
            case "mode" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    AgentMode nextMode = AgentMode.fromString(str(req, "mode"));
                    agent.setMode(nextMode);
                    sendToast(sender, true, agent.getPlayer().getEntityName() + " 已切换为 " + nextMode.id() + " 模式");
                }
            }
            case "persona" -> {
                SynapseAgent agent = registry.getAgent(name);
                String persona = str(req, "persona");
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else if (persona.isBlank()) {
                    sendToast(sender, false, "人设内容不能为空。");
                } else {
                    agent.setPersona(persona);
                    sendToast(sender, true, "已更新 " + agent.getPlayer().getEntityName() + " 的性格人设");
                }
            }
            case "stop" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    agent.cancelActiveSkill("玩家从面板中止了行动。");
                    sendToast(sender, true, "已停止 " + agent.getPlayer().getEntityName() + " 当前任务");
                }
            }
            case "teleport_here" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    Vec3d look = sender.getRotationVec(1.0f);
                    Vec3d target = sender.getPos().add(look.x * 2.0, 0.0, look.z * 2.0);
                    agent.getPlayer().teleport(sender.getServerWorld(), target.x, target.y, target.z, sender.getYaw() + 180.0f, 0.0f);
                    sendToast(sender, true, "已将 " + agent.getPlayer().getEntityName() + " 传送到你身边");
                }
            }
            case "quick_follow" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    agent.executeDirectSkill(new FollowPlayerSkill(sender.getEntityName(), 3.0),
                            "正在跟随 " + sender.getEntityName());
                    sendToast(sender, true, agent.getPlayer().getEntityName() + " 开始跟随你！");
                }
            }
            case "quick_gather_wood" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    agent.executeDirectSkill(new GatherBlockSkill("log", 8), "正在砍伐附近树木 (目标 8 个原木)");
                    sendToast(sender, true, agent.getPlayer().getEntityName() + " 开始去砍树！");
                }
            }
            case "quick_gather_stone" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    agent.executeDirectSkill(new GatherBlockSkill("stone", 12), "正在开采石头 (目标 12 个)");
                    sendToast(sender, true, agent.getPlayer().getEntityName() + " 开始去挖石头！");
                }
            }
            case "quick_shelter" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    agent.executeDirectSkill(new BuildShelterSkill(), "正在建造 5x5x3 庇护所");
                    sendToast(sender, true, agent.getPlayer().getEntityName() + " 开始搭庇护所！");
                }
            }
            default -> sendToast(sender, false, "未知操作: " + op);
        }

        sendStateSync(sender, registry, configManager);
    }

    private static void handleConfigUpdate(
            MinecraftServer server,
            ServerPlayerEntity sender,
            String rawJson,
            AiPlayerRegistry registry,
            ConfigManager configManager
    ) {
        if (!hasManagePermission(server, sender)) {
            sendToast(sender, false, "需要管理员权限 (OP 等级 2) 才能修改 API 配置。");
            return;
        }
        JsonObject req;
        try {
            req = JsonParser.parseString(rawJson).getAsJsonObject();
        } catch (Exception e) {
            sendToast(sender, false, "无效的配置数据。");
            return;
        }

        ModConfig cfg = configManager.get();
        String url = str(req, "apiBaseUrl");
        String model = str(req, "model");
        String newKey = str(req, "apiKey");
        boolean clearKey = req.has("clearKey") && req.get("clearKey").getAsBoolean();
        String lang = str(req, "language");
        String persona = str(req, "defaultPersona");

        if (!url.isBlank()) cfg.apiBaseUrl = url;
        if (!model.isBlank()) cfg.model = model;
        if (clearKey) {
            cfg.apiKey = "";
        } else if (!newKey.isBlank()) {
            cfg.apiKey = newKey;
        }
        if (!lang.isBlank()) cfg.language = lang;
        if (!persona.isBlank()) cfg.defaultPersona = persona;
        if (req.has("thinkIntervalTicks")) {
            cfg.thinkIntervalTicks = req.get("thinkIntervalTicks").getAsInt();
        }
        if (req.has("useToolCalling")) {
            cfg.useToolCalling = req.get("useToolCalling").getAsBoolean();
        }

        configManager.save();
        sendToast(sender, true, "✔ 配置已保存！(模型: " + cfg.model + ")");
        sendStateSync(sender, registry, configManager);
    }

    private static void handleTestApi(
            MinecraftServer server,
            ServerPlayerEntity sender,
            String rawJson,
            ConfigManager configManager,
            OpenAiCompatibleClient llmClient
    ) {
        if (!hasManagePermission(server, sender)) {
            sendToast(sender, false, "需要管理员权限才能测试 API 连接。");
            return;
        }

        ModConfig saved = configManager.get();
        ModConfig testCfg = new ModConfig();
        testCfg.apiBaseUrl = saved.apiBaseUrl;
        testCfg.apiKey = saved.apiKey;
        testCfg.model = saved.model;
        testCfg.requestTimeoutSeconds = saved.requestTimeoutSeconds;

        try {
            JsonObject req = JsonParser.parseString(rawJson).getAsJsonObject();
            String url = str(req, "apiBaseUrl");
            String model = str(req, "model");
            String key = str(req, "apiKey");
            boolean clearKey = req.has("clearKey") && req.get("clearKey").getAsBoolean();
            if (!url.isBlank()) testCfg.apiBaseUrl = url;
            if (!model.isBlank()) testCfg.model = model;
            if (clearKey) testCfg.apiKey = "";
            else if (!key.isBlank()) testCfg.apiKey = key;
        } catch (Exception ignored) {
            // Use saved config if payload empty
        }

        sendToast(sender, true, "正在测试连接 " + testCfg.model + " ...");
        llmClient.testConnection(testCfg).whenComplete((res, err) -> server.execute(() -> {
            if (sender.isRemoved()) return;
            if (err != null) {
                sendToast(sender, false, "✘ 测试异常: " + err.getMessage());
            } else {
                sendToast(sender, res.success(), (res.success() ? "✔ " : "✘ ") + res.message());
            }
        }));
    }

    private static String str(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return "";
        }
        return obj.get(key).getAsString().trim();
    }
}
