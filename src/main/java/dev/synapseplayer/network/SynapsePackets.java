package dev.synapseplayer.network;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.synapseplayer.SynapsePlayerMod;
import dev.synapseplayer.brain.AgentMode;
import dev.synapseplayer.brain.OpenAiCompatibleClient;
import dev.synapseplayer.brain.SynapseAgent;
import dev.synapseplayer.client.ClientPacketHandler;
import dev.synapseplayer.config.ConfigManager;
import dev.synapseplayer.config.ModConfig;
import dev.synapseplayer.core.AiPlayerRegistry;
import dev.synapseplayer.entity.SynapseServerPlayer;
import dev.synapseplayer.skills.BuildShelterSkill;
import dev.synapseplayer.skills.FollowPlayerSkill;
import dev.synapseplayer.skills.GatherBlockSkill;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Forge {@link SimpleChannel} networking layer bridging the in-game client GUI
 * with the server-side {@link AiPlayerRegistry}, {@link ConfigManager}, and {@link OpenAiCompatibleClient}.
 */
public final class SynapsePackets {
    private static final Gson GSON = new Gson();
    private static final String PROTOCOL_VERSION = "1";
    private static final AtomicBoolean REGISTERED = new AtomicBoolean(false);

    public static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(ResourceLocation.tryBuild(SynapsePlayerMod.MOD_ID, "main"))
            .networkProtocolVersion(() -> PROTOCOL_VERSION)
            .clientAcceptedVersions(v -> PROTOCOL_VERSION.equals(v)
                    || NetworkRegistry.ABSENT.equals(v)
                    || NetworkRegistry.ACCEPTVANILLA.equals(v))
            .serverAcceptedVersions(v -> PROTOCOL_VERSION.equals(v)
                    || NetworkRegistry.ABSENT.equals(v)
                    || NetworkRegistry.ACCEPTVANILLA.equals(v))
            .simpleChannel();

    private static volatile AiPlayerRegistry activeRegistry;
    private static volatile ConfigManager activeConfigManager;
    private static volatile OpenAiCompatibleClient activeLlmClient;

    private SynapsePackets() {
    }

    // ---- Packet records ----

    public record S2CSyncStatePacket(String rawJson) {
        public static void encode(S2CSyncStatePacket msg, FriendlyByteBuf buf) {
            buf.writeUtf(msg.rawJson, 65536);
        }

        public static S2CSyncStatePacket decode(FriendlyByteBuf buf) {
            return new S2CSyncStatePacket(buf.readUtf(65536));
        }

        public static void handle(S2CSyncStatePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientPacketHandler.handleSyncState(msg.rawJson)));
            ctx.setPacketHandled(true);
        }
    }

    public record S2CToastPacket(String rawJson) {
        public static void encode(S2CToastPacket msg, FriendlyByteBuf buf) {
            buf.writeUtf(msg.rawJson, 4096);
        }

        public static S2CToastPacket decode(FriendlyByteBuf buf) {
            return new S2CToastPacket(buf.readUtf(4096));
        }

        public static void handle(S2CToastPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientPacketHandler.handleToast(msg.rawJson)));
            ctx.setPacketHandled(true);
        }
    }

    public record S2COpenGuiPacket() {
        public static void encode(S2COpenGuiPacket msg, FriendlyByteBuf buf) {
            // Empty payload
        }

        public static S2COpenGuiPacket decode(FriendlyByteBuf buf) {
            return new S2COpenGuiPacket();
        }

        public static void handle(S2COpenGuiPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> ClientPacketHandler::handleOpenGui));
            ctx.setPacketHandled(true);
        }
    }

    public record C2SRequestStatePacket() {
        public static void encode(C2SRequestStatePacket msg, FriendlyByteBuf buf) {
            // Empty payload
        }

        public static C2SRequestStatePacket decode(FriendlyByteBuf buf) {
            return new C2SRequestStatePacket();
        }

        public static void handle(C2SRequestStatePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            ctx.enqueueWork(() -> {
                if (sender != null && activeRegistry != null && activeConfigManager != null) {
                    sendStateSync(sender, activeRegistry, activeConfigManager);
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    public record C2SAgentActionPacket(String rawJson) {
        public static void encode(C2SAgentActionPacket msg, FriendlyByteBuf buf) {
            buf.writeUtf(msg.rawJson, 32767);
        }

        public static C2SAgentActionPacket decode(FriendlyByteBuf buf) {
            return new C2SAgentActionPacket(buf.readUtf(32767));
        }

        public static void handle(C2SAgentActionPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            ctx.enqueueWork(() -> {
                if (sender != null && sender.getServer() != null
                        && activeRegistry != null && activeConfigManager != null) {
                    handleAgentAction(sender.getServer(), sender, msg.rawJson, activeRegistry, activeConfigManager);
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    public record C2SUpdateConfigPacket(String rawJson) {
        public static void encode(C2SUpdateConfigPacket msg, FriendlyByteBuf buf) {
            buf.writeUtf(msg.rawJson, 32767);
        }

        public static C2SUpdateConfigPacket decode(FriendlyByteBuf buf) {
            return new C2SUpdateConfigPacket(buf.readUtf(32767));
        }

        public static void handle(C2SUpdateConfigPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            ctx.enqueueWork(() -> {
                if (sender != null && sender.getServer() != null
                        && activeRegistry != null && activeConfigManager != null) {
                    handleConfigUpdate(sender.getServer(), sender, msg.rawJson, activeRegistry, activeConfigManager);
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    public record C2STestApiPacket(String rawJson) {
        public static void encode(C2STestApiPacket msg, FriendlyByteBuf buf) {
            buf.writeUtf(msg.rawJson, 32767);
        }

        public static C2STestApiPacket decode(FriendlyByteBuf buf) {
            return new C2STestApiPacket(buf.readUtf(32767));
        }

        public static void handle(C2STestApiPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            ctx.enqueueWork(() -> {
                if (sender != null && sender.getServer() != null
                        && activeConfigManager != null && activeLlmClient != null) {
                    handleTestApi(sender.getServer(), sender, msg.rawJson, activeConfigManager, activeLlmClient);
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    // ---- Registration ----

    public static void register(
            AiPlayerRegistry registry,
            ConfigManager configManager,
            OpenAiCompatibleClient llmClient
    ) {
        activeRegistry = registry;
        activeConfigManager = configManager;
        activeLlmClient = llmClient;

        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }

        int id = 0;
        CHANNEL.registerMessage(id++, S2CSyncStatePacket.class,
                S2CSyncStatePacket::encode, S2CSyncStatePacket::decode, S2CSyncStatePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, S2CToastPacket.class,
                S2CToastPacket::encode, S2CToastPacket::decode, S2CToastPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, S2COpenGuiPacket.class,
                S2COpenGuiPacket::encode, S2COpenGuiPacket::decode, S2COpenGuiPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, C2SRequestStatePacket.class,
                C2SRequestStatePacket::encode, C2SRequestStatePacket::decode, C2SRequestStatePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, C2SAgentActionPacket.class,
                C2SAgentActionPacket::encode, C2SAgentActionPacket::decode, C2SAgentActionPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, C2SUpdateConfigPacket.class,
                C2SUpdateConfigPacket::encode, C2SUpdateConfigPacket::decode, C2SUpdateConfigPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, C2STestApiPacket.class,
                C2STestApiPacket::encode, C2STestApiPacket::decode, C2STestApiPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    // ---- Server -> Client helpers ----

    public static void sendOpenGui(ServerPlayer player, AiPlayerRegistry registry, ConfigManager configManager) {
        sendStateSync(player, registry, configManager);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new S2COpenGuiPacket());
    }

    public static void sendStateSync(
            ServerPlayer player,
            AiPlayerRegistry registry,
            ConfigManager configManager
    ) {
        JsonObject root = new JsonObject();

        // Active agents array
        JsonArray agentsArr = new JsonArray();
        for (SynapseAgent agent : registry.getAllAgents()) {
            SynapseServerPlayer p = agent.getPlayer();
            JsonObject a = new JsonObject();
            a.addProperty("name", p.getScoreboardName());
            a.addProperty("mode", agent.getMode().id());
            a.addProperty("hp", Math.round(p.getHealth() * 10.0) / 10.0);
            a.addProperty("maxHp", Math.round(p.getMaxHealth() * 10.0) / 10.0);
            a.addProperty("food", p.getFoodData().getFoodLevel());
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

        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new S2CSyncStatePacket(GSON.toJson(root)));
    }

    public static void sendToast(ServerPlayer player, boolean success, String message) {
        JsonObject obj = new JsonObject();
        obj.addProperty("success", success);
        obj.addProperty("message", message == null ? "" : message);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new S2CToastPacket(GSON.toJson(obj)));
    }

    private static boolean hasManagePermission(MinecraftServer server, ServerPlayer player) {
        return server.isSingleplayer() || player.hasPermissions(2);
    }

    // ---- Server-side request handlers ----

    private static void handleAgentAction(
            MinecraftServer server,
            ServerPlayer sender,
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
                Vec3 look = sender.getViewVector(1.0f);
                Vec3 pos = sender.position().add(look.x * 2.0, 0.0, look.z * 2.0);
                var result = registry.spawnAgent(
                        server, sender.serverLevel(), name, pos, sender.getYRot() + 180.0f, 0.0f, mode, null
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
                    agent.receivePlayerMessage(sender.getScoreboardName(), msg);
                    sendToast(sender, true, "已发送给 " + agent.getPlayer().getScoreboardName() + "，正在思考...");
                }
            }
            case "mode" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    AgentMode nextMode = AgentMode.fromString(str(req, "mode"));
                    agent.setMode(nextMode);
                    sendToast(sender, true, agent.getPlayer().getScoreboardName() + " 已切换为 " + nextMode.id() + " 模式");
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
                    sendToast(sender, true, "已更新 " + agent.getPlayer().getScoreboardName() + " 的性格人设");
                }
            }
            case "stop" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    agent.cancelActiveSkill("玩家从面板中止了行动。");
                    sendToast(sender, true, "已停止 " + agent.getPlayer().getScoreboardName() + " 当前任务");
                }
            }
            case "teleport_here" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    Vec3 look = sender.getViewVector(1.0f);
                    Vec3 target = sender.position().add(look.x * 2.0, 0.0, look.z * 2.0);
                    agent.getPlayer().teleportTo(sender.serverLevel(), target.x, target.y, target.z, sender.getYRot() + 180.0f, 0.0f);
                    sendToast(sender, true, "已将 " + agent.getPlayer().getScoreboardName() + " 传送到你身边");
                }
            }
            case "quick_follow" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    agent.executeDirectSkill(new FollowPlayerSkill(sender.getScoreboardName(), 3.0),
                            "正在跟随 " + sender.getScoreboardName());
                    sendToast(sender, true, agent.getPlayer().getScoreboardName() + " 开始跟随你！");
                }
            }
            case "quick_gather_wood" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    agent.executeDirectSkill(new GatherBlockSkill("log", 8), "正在砍伐附近树木 (目标 8 个原木)");
                    sendToast(sender, true, agent.getPlayer().getScoreboardName() + " 开始去砍树！");
                }
            }
            case "quick_gather_stone" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    agent.executeDirectSkill(new GatherBlockSkill("stone", 12), "正在开采石头 (目标 12 个)");
                    sendToast(sender, true, agent.getPlayer().getScoreboardName() + " 开始去挖石头！");
                }
            }
            case "quick_shelter" -> {
                SynapseAgent agent = registry.getAgent(name);
                if (agent == null) {
                    sendToast(sender, false, "未找到 AI 玩家 " + name);
                } else {
                    agent.executeDirectSkill(new BuildShelterSkill(), "正在建造 5x5x3 庇护所");
                    sendToast(sender, true, agent.getPlayer().getScoreboardName() + " 开始搭庇护所！");
                }
            }
            default -> sendToast(sender, false, "未知操作: " + op);
        }

        sendStateSync(sender, registry, configManager);
    }

    private static void handleConfigUpdate(
            MinecraftServer server,
            ServerPlayer sender,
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
            ServerPlayer sender,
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
