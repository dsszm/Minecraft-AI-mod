package dev.synapseplayer.client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.synapseplayer.network.SynapsePackets;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Native Minecraft graphical control panel for SynapsePlayer (opened via hotkey K or /ai gui).
 * <p>
 * Tab 1 (伙伴管理): One-click spawn/remove, live telemetry, chat/instruction box, quick action buttons, persona editor.
 * Tab 2 (API与模型设置): One-click provider presets (DeepSeek, Ollama, OpenAI, Qwen), form inputs, and live API connection tester.
 */
public final class SynapseControlScreen extends Screen {
    private static final Gson GSON = new Gson();
    private static final String[] MODES = {"autonomous", "assistant", "passive"};
    private static final int[] INTERVAL_CHOICES = {60, 100, 200, 300}; // 3s, 5s, 10s, 15s

    private enum Tab {
        AGENTS,
        CONFIG
    }

    private Tab currentTab = Tab.AGENTS;
    private String selectedAgentName = "";
    private int spawnModeIndex = 0;

    // Preserved form inputs across tab switches / rebuilds
    private String draftSpawnName = "LingXi";
    private String draftAskText = "";
    private String draftPersonaText = "";
    private String lastPersonaAgent = "";

    // Config draft values
    private boolean configDraftInitialized = false;
    private String draftUrl = "";
    private String draftModel = "";
    private String draftKey = "";
    private boolean draftClearKey = false;
    private String draftLanguage = "zh-CN";
    private int draftIntervalTicks = 100;
    private boolean draftToolCalling = true;
    private String draftDefaultPersona = "";

    // Active widget references
    private EditBox spawnNameField;
    private EditBox askField;
    private EditBox personaField;

    private EditBox urlField;
    private EditBox modelField;
    private EditBox keyField;
    private EditBox defaultPersonaField;

    private int panelLeft;
    private int panelTop;
    private int panelWidth;
    private int panelHeight;
    private int leftColWidth;
    private int rightColX;
    private int rightColWidth;

    private int refreshCounter = 0;
    private int lastKnownAgentCount = -1;

    public SynapseControlScreen() {
        super(Component.literal("灵犀玩家 SynapsePlayer 控制面板"));
    }

    @Override
    public boolean isPauseScreen() {
        // Keep game world & AI running live while using the dashboard
        return false;
    }

    public void onServerStateUpdated() {
        if (!configDraftInitialized) {
            loadDraftFromSyncedConfig();
        }
        List<ClientGuiState.AgentView> agents = ClientGuiState.getAgents();
        boolean selectionStillExists = false;
        for (ClientGuiState.AgentView a : agents) {
            if (a.name().equalsIgnoreCase(selectedAgentName)) {
                selectionStillExists = true;
                break;
            }
        }
        if (!selectionStillExists) {
            selectedAgentName = agents.isEmpty() ? "" : agents.get(0).name();
        }

        // Rebuild widget list only when agent list membership changes on AGENTS tab
        if (currentTab == Tab.AGENTS && agents.size() != lastKnownAgentCount) {
            rebuildKeepingDrafts();
        } else if (currentTab == Tab.AGENTS && !selectedAgentName.equals(lastPersonaAgent)) {
            syncSelectedPersonaField();
        } else if (currentTab == Tab.CONFIG && !configDraftInitialized) {
            rebuildKeepingDrafts();
        }
    }

    private void loadDraftFromSyncedConfig() {
        ClientGuiState.ConfigView cfg = ClientGuiState.getConfig();
        draftUrl = cfg.apiBaseUrl();
        draftModel = cfg.model();
        draftKey = "";
        draftClearKey = false;
        draftLanguage = cfg.language().isBlank() ? "zh-CN" : cfg.language();
        draftIntervalTicks = cfg.thinkIntervalTicks() <= 0 ? 100 : cfg.thinkIntervalTicks();
        draftToolCalling = cfg.useToolCalling();
        draftDefaultPersona = cfg.defaultPersona();
        configDraftInitialized = true;
    }

    @Override
    protected void init() {
        super.init();
        if (!configDraftInitialized && ClientGuiState.getSyncVersion() > 0) {
            loadDraftFromSyncedConfig();
        }

        panelWidth = Math.min(this.width - 20, 448);
        panelHeight = Math.min(this.height - 20, 286);
        panelLeft = (this.width - panelWidth) / 2;
        panelTop = (this.height - panelHeight) / 2;
        leftColWidth = Math.min(126, panelWidth / 3);
        rightColX = panelLeft + leftColWidth + 14;
        rightColWidth = panelLeft + panelWidth - rightColX - 8;

        // Top navigation bar tabs & close button
        int tabY = panelTop + 5;
        addRenderableWidget(Button.builder(
                        Component.literal(currentTab == Tab.AGENTS ? "▶ 伙伴管理" : "伙伴管理"),
                        btn -> switchTab(Tab.AGENTS))
                .bounds(panelLeft + panelWidth - 210, tabY, 82, 18)
                .build());

        addRenderableWidget(Button.builder(
                        Component.literal(currentTab == Tab.CONFIG ? "▶ API设置" : "API设置"),
                        btn -> switchTab(Tab.CONFIG))
                .bounds(panelLeft + panelWidth - 124, tabY, 82, 18)
                .build());

        addRenderableWidget(Button.builder(Component.literal("✕"), btn -> onClose())
                .bounds(panelLeft + panelWidth - 36, tabY, 28, 18)
                .build());

        if (currentTab == Tab.AGENTS) {
            initAgentsTab();
        } else {
            initConfigTab();
        }
    }

    private void initAgentsTab() {
        List<ClientGuiState.AgentView> agents = ClientGuiState.getAgents();
        lastKnownAgentCount = agents.size();
        if (selectedAgentName.isEmpty() && !agents.isEmpty()) {
            selectedAgentName = agents.get(0).name();
        }

        int spawnY = panelTop + 31;
        int x = panelLeft + 8;

        // Spawn bar: Name input + Mode selector + Spawn button + Refresh button
        spawnNameField = new EditBox(this.font, x + 36, spawnY, 96, 18, Component.literal("AI名称"));
        spawnNameField.setMaxLength(16);
        spawnNameField.setValue(draftSpawnName);
        spawnNameField.setHint(Component.literal("如 LingXi"));
        spawnNameField.setResponder(val -> draftSpawnName = val);
        addRenderableWidget(spawnNameField);

        addRenderableWidget(Button.builder(
                        Component.literal("模式:" + modeLabel(MODES[spawnModeIndex])),
                        btn -> {
                            spawnModeIndex = (spawnModeIndex + 1) % MODES.length;
                            btn.setMessage(Component.literal("模式:" + modeLabel(MODES[spawnModeIndex])));
                        })
                .bounds(x + 136, spawnY, 96, 18)
                .build());

        addRenderableWidget(Button.builder(Component.literal("+ 召唤 AI"), btn -> sendSpawn())
                .bounds(x + 236, spawnY, 74, 18)
                .build());

        addRenderableWidget(Button.builder(Component.literal("刷新"), btn -> requestServerSync())
                .bounds(panelLeft + panelWidth - 52, spawnY, 44, 18)
                .build());

        // Left column: clickable online AI player list
        int listTop = panelTop + 72;
        int maxVisible = Math.min(agents.size(), 6);
        for (int i = 0; i < maxVisible; i++) {
            ClientGuiState.AgentView agent = agents.get(i);
            boolean selected = agent.name().equalsIgnoreCase(selectedAgentName);
            String label = (selected ? "▸ " : "  ") + agent.name() + " ♥" + (int) Math.ceil(agent.hp());
            addRenderableWidget(Button.builder(Component.literal(label), btn -> {
                        selectedAgentName = agent.name();
                        lastPersonaAgent = "";
                        rebuildKeepingDrafts();
                    })
                    .bounds(panelLeft + 10, listTop + i * 24, leftColWidth - 4, 20)
                    .build());
        }

        // Right column: controls for selected AI
        ClientGuiState.AgentView selected = findSelectedAgent();
        if (selected != null) {
            int askY = panelTop + 134;
            int sendBtnW = 46;
            askField = new EditBox(this.font, rightColX, askY, rightColWidth - sendBtnW - 4, 18, Component.literal("指令"));
            askField.setMaxLength(200);
            askField.setValue(draftAskText);
            askField.setHint(Component.literal("给 " + selected.name() + " 发消息，如: 帮我砍点橡木做工作台"));
            askField.setResponder(val -> draftAskText = val);
            addRenderableWidget(askField);

            addRenderableWidget(Button.builder(Component.literal("发送"), btn -> sendAskToSelected())
                    .bounds(rightColX + rightColWidth - sendBtnW, askY, sendBtnW, 18)
                    .build());

            // 2 rows x 4 quick-action buttons
            int btnGap = 4;
            int qBtnW = (rightColWidth - btnGap * 3) / 4;
            int row1Y = panelTop + 158;
            int row2Y = panelTop + 180;

            addRenderableWidget(Button.builder(Component.literal("跟随我"), btn -> sendSimpleOp("quick_follow"))
                    .bounds(rightColX, row1Y, qBtnW, 18).build());
            addRenderableWidget(Button.builder(Component.literal("去砍树"), btn -> sendSimpleOp("quick_gather_wood"))
                    .bounds(rightColX + (qBtnW + btnGap), row1Y, qBtnW, 18).build());
            addRenderableWidget(Button.builder(Component.literal("挖石头"), btn -> sendSimpleOp("quick_gather_stone"))
                    .bounds(rightColX + (qBtnW + btnGap) * 2, row1Y, qBtnW, 18).build());
            addRenderableWidget(Button.builder(Component.literal("建庇护所"), btn -> sendSimpleOp("quick_shelter"))
                    .bounds(rightColX + (qBtnW + btnGap) * 3, row1Y, qBtnW, 18).build());

            addRenderableWidget(Button.builder(Component.literal("切换模式"), btn -> cycleSelectedMode(selected))
                    .bounds(rightColX, row2Y, qBtnW, 18).build());
            addRenderableWidget(Button.builder(Component.literal("停止行动"), btn -> sendSimpleOp("stop"))
                    .bounds(rightColX + (qBtnW + btnGap), row2Y, qBtnW, 18).build());
            addRenderableWidget(Button.builder(Component.literal("传送过来"), btn -> sendSimpleOp("teleport_here"))
                    .bounds(rightColX + (qBtnW + btnGap) * 2, row2Y, qBtnW, 18).build());
            addRenderableWidget(Button.builder(Component.literal("移除 AI"), btn -> sendSimpleOp("remove"))
                    .bounds(rightColX + (qBtnW + btnGap) * 3, row2Y, qBtnW, 18).build());

            // Persona editor row
            int personaY = panelTop + 216;
            int savePersonaW = 52;
            if (!selected.name().equals(lastPersonaAgent)) {
                draftPersonaText = selected.persona();
                lastPersonaAgent = selected.name();
            }
            personaField = new EditBox(this.font, rightColX, personaY, rightColWidth - savePersonaW - 4, 18, Component.literal("人设"));
            personaField.setMaxLength(240);
            personaField.setValue(draftPersonaText);
            personaField.setResponder(val -> draftPersonaText = val);
            addRenderableWidget(personaField);

            addRenderableWidget(Button.builder(Component.literal("改人设"), btn -> sendPersonaUpdate())
                    .bounds(rightColX + rightColWidth - savePersonaW, personaY, savePersonaW, 18)
                    .build());
        } else {
            askField = null;
            personaField = null;
        }
    }

    private void initConfigTab() {
        int x = panelLeft + 10;
        int innerW = panelWidth - 20;

        // Provider quick presets row
        int presetY = panelTop + 32;
        int pGap = 4;
        int pW = (innerW - pGap * 4) / 5;
        addRenderableWidget(Button.builder(Component.literal("DeepSeek"), btn ->
                        applyPreset("https://api.deepseek.com/v1", "deepseek-chat", false, true, "已套用 DeepSeek (deepseek-chat) 预设"))
                .bounds(x, presetY, pW, 18).build());
        addRenderableWidget(Button.builder(Component.literal("DeepSeek-R1"), btn ->
                        applyPreset("https://api.deepseek.com/v1", "deepseek-reasoner", false, false, "已套用 DeepSeek-R1 预设"))
                .bounds(x + (pW + pGap), presetY, pW, 18).build());
        addRenderableWidget(Button.builder(Component.literal("本地Ollama"), btn ->
                        applyPreset("http://localhost:11434/v1", "qwen2.5:7b", true, false, "已套用本地 Ollama 预设（无需密钥）"))
                .bounds(x + (pW + pGap) * 2, presetY, pW, 18).build());
        addRenderableWidget(Button.builder(Component.literal("OpenAI"), btn ->
                        applyPreset("https://api.openai.com/v1", "gpt-4o-mini", false, true, "已套用 OpenAI 预设"))
                .bounds(x + (pW + pGap) * 3, presetY, pW, 18).build());
        addRenderableWidget(Button.builder(Component.literal("通义千问"), btn ->
                        applyPreset("https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus", false, true, "已套用通义千问预设"))
                .bounds(x + (pW + pGap) * 4, presetY, pW, 18).build());

        int labelW = 74;
        int fieldX = x + labelW;
        int fieldW = innerW - labelW;

        // API Base URL
        urlField = new EditBox(this.font, fieldX, panelTop + 60, fieldW, 18, Component.literal("API URL"));
        urlField.setMaxLength(256);
        urlField.setValue(draftUrl);
        urlField.setResponder(v -> draftUrl = v);
        addRenderableWidget(urlField);

        // Model ID
        modelField = new EditBox(this.font, fieldX, panelTop + 86, fieldW, 18, Component.literal("Model"));
        modelField.setMaxLength(128);
        modelField.setValue(draftModel);
        modelField.setResponder(v -> draftModel = v);
        addRenderableWidget(modelField);

        // API Key + Clear button
        int clearW = 44;
        ClientGuiState.ConfigView cfg = ClientGuiState.getConfig();
        keyField = new EditBox(this.font, fieldX, panelTop + 112, fieldW - clearW - 4, 18, Component.literal("API Key"));
        keyField.setMaxLength(256);
        keyField.setValue(draftKey);
        keyField.setHint(Component.literal(
                draftClearKey ? "已标记清空（保存后生效）"
                        : (cfg.hasApiKey() ? "已保存: " + cfg.maskedApiKey() + "（留空保持不变）" : "粘贴 API Key，本地 Ollama 可留空")
        ));
        keyField.setResponder(v -> {
            draftKey = v;
            if (!v.isBlank()) draftClearKey = false;
        });
        addRenderableWidget(keyField);

        addRenderableWidget(Button.builder(Component.literal("清空"), btn -> {
                    draftKey = "";
                    draftClearKey = true;
                    keyField.setValue("");
                    keyField.setHint(Component.literal("已标记清空（保存后生效）"));
                    ClientGuiState.setLocalToast(true, "已清空密钥输入，点击「保存配置」生效");
                })
                .bounds(fieldX + fieldW - clearW, panelTop + 112, clearW, 18)
                .build());

        // Default Persona
        defaultPersonaField = new EditBox(this.font, fieldX, panelTop + 138, fieldW, 18, Component.literal("默认人设"));
        defaultPersonaField.setMaxLength(300);
        defaultPersonaField.setValue(draftDefaultPersona);
        defaultPersonaField.setResponder(v -> draftDefaultPersona = v);
        addRenderableWidget(defaultPersonaField);

        // Toggles Row
        int toggleY = panelTop + 168;
        int tW = (innerW - 8) / 3;
        addRenderableWidget(Button.builder(
                        Component.literal("函数调用: " + (draftToolCalling ? "开" : "关")),
                        btn -> {
                            draftToolCalling = !draftToolCalling;
                            btn.setMessage(Component.literal("函数调用: " + (draftToolCalling ? "开" : "关")));
                        })
                .bounds(x, toggleY, tW, 18).build());

        addRenderableWidget(Button.builder(
                        Component.literal("对话语言: " + (draftLanguage.startsWith("zh") ? "简体中文" : "English")),
                        btn -> {
                            draftLanguage = draftLanguage.startsWith("zh") ? "en-US" : "zh-CN";
                            btn.setMessage(Component.literal("对话语言: " + (draftLanguage.startsWith("zh") ? "简体中文" : "English")));
                        })
                .bounds(x + tW + 4, toggleY, tW, 18).build());

        addRenderableWidget(Button.builder(
                        Component.literal("思考间隔: " + (draftIntervalTicks / 20) + "秒"),
                        btn -> {
                            int next = INTERVAL_CHOICES[0];
                            for (int i = 0; i < INTERVAL_CHOICES.length; i++) {
                                if (INTERVAL_CHOICES[i] == draftIntervalTicks) {
                                    next = INTERVAL_CHOICES[(i + 1) % INTERVAL_CHOICES.length];
                                    break;
                                }
                            }
                            draftIntervalTicks = next;
                            btn.setMessage(Component.literal("思考间隔: " + (draftIntervalTicks / 20) + "秒"));
                        })
                .bounds(x + (tW + 4) * 2, toggleY, tW, 18).build());

        // Save & Test Connection Buttons
        int actionY = panelTop + 202;
        int halfW = (innerW - 10) / 2;
        addRenderableWidget(Button.builder(Component.literal("✔ 保存配置"), btn -> sendSaveConfig())
                .bounds(x, actionY, halfW, 22).build());

        addRenderableWidget(Button.builder(Component.literal("⚡ 测试 API 连接"), btn -> sendTestApi())
                .bounds(x + halfW + 10, actionY, halfW, 22).build());
    }

    private void applyPreset(String url, String model, boolean clearKey, boolean tools, String toast) {
        draftUrl = url;
        draftModel = model;
        draftToolCalling = tools;
        if (clearKey) {
            draftKey = "";
            draftClearKey = true;
        }
        ClientGuiState.setLocalToast(true, toast + "（别忘了点「保存配置」）");
        rebuildKeepingDrafts();
    }

    private void switchTab(Tab next) {
        if (currentTab != next) {
            currentTab = next;
            if (next == Tab.CONFIG && !configDraftInitialized) {
                loadDraftFromSyncedConfig();
            }
            rebuildKeepingDrafts();
        }
    }

    private void rebuildKeepingDrafts() {
        this.clearWidgets();
        this.init();
    }

    private void syncSelectedPersonaField() {
        ClientGuiState.AgentView selected = findSelectedAgent();
        if (selected != null && personaField != null) {
            draftPersonaText = selected.persona();
            lastPersonaAgent = selected.name();
            personaField.setValue(draftPersonaText);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (spawnNameField != null) spawnNameField.tick();
        if (askField != null) askField.tick();
        if (personaField != null) personaField.tick();
        if (urlField != null) urlField.tick();
        if (modelField != null) modelField.tick();
        if (keyField != null) keyField.tick();
        if (defaultPersonaField != null) defaultPersonaField.tick();

        // Periodically refresh live agent HP / task / thinking status every ~1 second
        refreshCounter++;
        if (refreshCounter >= 20) {
            refreshCounter = 0;
            requestServerSync();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Press Enter in askField to send immediately!
        if (currentTab == Tab.AGENTS && askField != null && askField.isFocused()
                && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            sendAskToSelected();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);

        // Main panel backdrop & crisp cyan border
        graphics.fill(panelLeft, panelTop, panelLeft + panelWidth, panelTop + panelHeight, 0xE6141923);
        graphics.renderOutline(panelLeft, panelTop, panelWidth, panelHeight, 0xFF38BDF8);

        // Header bar
        graphics.fill(panelLeft + 1, panelTop + 1, panelLeft + panelWidth - 1, panelTop + 26, 0xFF1E293B);
        graphics.drawString(this.font, "✦ 灵犀玩家 SynapsePlayer", panelLeft + 10, panelTop + 9, 0xFF38BDF8, true);

        if (currentTab == Tab.AGENTS) {
            renderAgentsTabBackground(graphics);
        } else {
            renderConfigTabBackground(graphics);
        }

        // Bottom status / toast bar
        int footerY = panelTop + panelHeight - 20;
        graphics.fill(panelLeft + 1, footerY, panelLeft + panelWidth - 1, panelTop + panelHeight - 1, 0xFF0F172A);
        String toast = ClientGuiState.getToastMessage();
        if (!toast.isEmpty()) {
            int color = ClientGuiState.isToastSuccess() ? 0xFF4ADE80 : 0xFFF87171;
            graphics.drawString(this.font, clipText(toast, panelWidth - 20), panelLeft + 10, footerY + 6, color, true);
        } else {
            ClientGuiState.ConfigView cfg = ClientGuiState.getConfig();
            String hint = "当前模型: " + cfg.model() + "  |  提示: 按 K 随时开关面板，聊天栏也可直接 @AI名字 对话";
            graphics.drawString(this.font, clipText(hint, panelWidth - 20), panelLeft + 10, footerY + 6, 0xFF94A3B8, true);
        }

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderAgentsTabBackground(GuiGraphics graphics) {
        graphics.drawString(this.font, "名字:", panelLeft + 10, panelTop + 36, 0xFFCBD5E1, true);

        // Left list panel container
        int bodyTop = panelTop + 55;
        int bodyBottom = panelTop + panelHeight - 25;
        graphics.fill(panelLeft + 6, bodyTop, panelLeft + leftColWidth + 10, bodyBottom, 0xAA0F172A);
        graphics.renderOutline(panelLeft + 6, bodyTop, leftColWidth + 4, bodyBottom - bodyTop, 0xFF334155);

        List<ClientGuiState.AgentView> agents = ClientGuiState.getAgents();
        graphics.drawString(this.font, "在线 AI (" + agents.size() + ")", panelLeft + 12, bodyTop + 5, 0xFF93C5FD, true);

        if (agents.isEmpty()) {
            graphics.drawString(this.font, "暂无在线 AI", panelLeft + 18, bodyTop + 44, 0xFF94A3B8, true);
            graphics.drawString(this.font, "点上方「+召唤AI」", panelLeft + 12, bodyTop + 58, 0xFF64748B, true);
        }

        // Right detail panel container
        graphics.fill(rightColX - 4, bodyTop, panelLeft + panelWidth - 6, bodyBottom, 0xAA0F172A);
        graphics.renderOutline(rightColX - 4, bodyTop, rightColWidth + 6, bodyBottom - bodyTop, 0xFF334155);

        ClientGuiState.AgentView sel = findSelectedAgent();
        if (sel == null) {
            graphics.drawCenteredString(this.font, "先召唤或从左侧选中一名 AI 玩家",
                    rightColX + rightColWidth / 2, bodyTop + 76, 0xFF94A3B8);
            return;
        }

        // Telemetry info card
        int cardY = bodyTop + 6;
        int maxTextW = rightColWidth - 8;
        String line1 = String.format("%s [%s]  坐标(%d,%d,%d)",
                sel.name(), modeLabel(sel.mode()), sel.x(), sel.y(), sel.z());
        String line2 = String.format("血量 %.1f/%.0f  饱食 %d/20  状态: %s%s",
                sel.hp(), sel.maxHp(), sel.food(), sel.task(), sel.thinking() ? " [思考中...]" : "");

        graphics.drawString(this.font, clipText(line1, maxTextW), rightColX + 2, cardY, 0xFF38BDF8, true);
        graphics.drawString(this.font, clipText(line2, maxTextW), rightColX + 2, cardY + 13, 0xFFE2E8F0, true);

        String thoughtText = sel.lastThought().isEmpty() ? "思考: (等待中)" : "思考: " + sel.lastThought();
        graphics.drawString(this.font, clipText(thoughtText, maxTextW), rightColX + 2, cardY + 27, 0xFFCBD5E1, true);

        if (!sel.lastError().isEmpty()) {
            graphics.drawString(this.font, clipText("⚠ 错误: " + sel.lastError(), maxTextW),
                    rightColX + 2, cardY + 41, 0xFFF87171, true);
        } else {
            String outcome = sel.lastOutcome().isEmpty() ? "最近: 就绪" : "最近: " + sel.lastOutcome();
            graphics.drawString(this.font, clipText(outcome, maxTextW),
                    rightColX + 2, cardY + 41, 0xFF94A3B8, true);
        }

        graphics.drawString(this.font, "指令/聊天 (按回车发送):", rightColX + 2, panelTop + 122, 0xFF93C5FD, true);
        graphics.drawString(this.font, "性格人设:", rightColX + 2, panelTop + 204, 0xFF93C5FD, true);
    }

    private void renderConfigTabBackground(GuiGraphics graphics) {
        int x = panelLeft + 10;
        graphics.drawString(this.font, "API 地址:", x, panelTop + 65, 0xFFE2E8F0, true);
        graphics.drawString(this.font, "模型 ID:", x, panelTop + 91, 0xFFE2E8F0, true);
        graphics.drawString(this.font, "API 密钥:", x, panelTop + 117, 0xFFE2E8F0, true);
        graphics.drawString(this.font, "默认人设:", x, panelTop + 143, 0xFFE2E8F0, true);
        graphics.drawString(this.font, "提示: DeepSeek 模型请填 deepseek-chat；本地 Ollama 无需密钥。",
                x, panelTop + 234, 0xFF94A3B8, true);
    }

    private ClientGuiState.AgentView findSelectedAgent() {
        for (ClientGuiState.AgentView a : ClientGuiState.getAgents()) {
            if (a.name().equalsIgnoreCase(selectedAgentName)) {
                return a;
            }
        }
        return null;
    }

    private void requestServerSync() {
        if (ClientPacketHandler.canSendToServer()) {
            SynapsePackets.CHANNEL.sendToServer(new SynapsePackets.C2SRequestStatePacket());
        }
    }

    private void sendSpawn() {
        String name = draftSpawnName.trim();
        if (name.isEmpty()) {
            ClientGuiState.setLocalToast(false, "请先输入 AI 玩家名字（2-16位英文字母/数字）。");
            return;
        }
        JsonObject req = new JsonObject();
        req.addProperty("op", "spawn");
        req.addProperty("name", name);
        req.addProperty("mode", MODES[spawnModeIndex]);
        sendPacket(new SynapsePackets.C2SAgentActionPacket(GSON.toJson(req)));
        selectedAgentName = name;
    }

    private void sendAskToSelected() {
        if (selectedAgentName.isEmpty()) return;
        String text = draftAskText.trim();
        if (text.isEmpty()) {
            ClientGuiState.setLocalToast(false, "请先输入想让 AI 做的事情或对话内容。");
            return;
        }
        JsonObject req = new JsonObject();
        req.addProperty("op", "ask");
        req.addProperty("name", selectedAgentName);
        req.addProperty("message", text);
        sendPacket(new SynapsePackets.C2SAgentActionPacket(GSON.toJson(req)));
        draftAskText = "";
        if (askField != null) askField.setValue("");
    }

    private void sendSimpleOp(String op) {
        if (selectedAgentName.isEmpty()) return;
        JsonObject req = new JsonObject();
        req.addProperty("op", op);
        req.addProperty("name", selectedAgentName);
        sendPacket(new SynapsePackets.C2SAgentActionPacket(GSON.toJson(req)));
    }

    private void cycleSelectedMode(ClientGuiState.AgentView selected) {
        int idx = 0;
        for (int i = 0; i < MODES.length; i++) {
            if (MODES[i].equalsIgnoreCase(selected.mode())) {
                idx = (i + 1) % MODES.length;
                break;
            }
        }
        JsonObject req = new JsonObject();
        req.addProperty("op", "mode");
        req.addProperty("name", selected.name());
        req.addProperty("mode", MODES[idx]);
        sendPacket(new SynapsePackets.C2SAgentActionPacket(GSON.toJson(req)));
    }

    private void sendPersonaUpdate() {
        if (selectedAgentName.isEmpty()) return;
        JsonObject req = new JsonObject();
        req.addProperty("op", "persona");
        req.addProperty("name", selectedAgentName);
        req.addProperty("persona", draftPersonaText.trim());
        sendPacket(new SynapsePackets.C2SAgentActionPacket(GSON.toJson(req)));
    }

    private void sendSaveConfig() {
        JsonObject req = new JsonObject();
        req.addProperty("apiBaseUrl", draftUrl.trim());
        req.addProperty("model", draftModel.trim());
        req.addProperty("apiKey", draftKey.trim());
        req.addProperty("clearKey", draftClearKey);
        req.addProperty("language", draftLanguage);
        req.addProperty("thinkIntervalTicks", draftIntervalTicks);
        req.addProperty("useToolCalling", draftToolCalling);
        req.addProperty("defaultPersona", draftDefaultPersona.trim());
        sendPacket(new SynapsePackets.C2SUpdateConfigPacket(GSON.toJson(req)));
        draftKey = "";
        draftClearKey = false;
        if (keyField != null) keyField.setValue("");
    }

    private void sendTestApi() {
        JsonObject req = new JsonObject();
        req.addProperty("apiBaseUrl", draftUrl.trim());
        req.addProperty("model", draftModel.trim());
        req.addProperty("apiKey", draftKey.trim());
        req.addProperty("clearKey", draftClearKey);
        sendPacket(new SynapsePackets.C2STestApiPacket(GSON.toJson(req)));
    }

    private static void sendPacket(Object packet) {
        if (!ClientPacketHandler.canSendToServer()) {
            ClientGuiState.setLocalToast(false, "当前服务器未安装 SynapsePlayer 模组。");
            return;
        }
        SynapsePackets.CHANNEL.sendToServer(packet);
    }

    private String clipText(String text, int maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (this.font.width(text) <= maxWidth) return text;
        return this.font.plainSubstrByWidth(text, Math.max(10, maxWidth - 10)) + "...";
    }

    private static String modeLabel(String mode) {
        return switch (mode == null ? "" : mode.toLowerCase()) {
            case "assistant" -> "贴身助手";
            case "passive" -> "待机被动";
            default -> "自主生存";
        };
    }
}
