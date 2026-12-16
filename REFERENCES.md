# 参考资料与原创性声明（References & Attribution）

**SynapsePlayer（灵犀玩家）** 的全部 Java 源代码、类结构、协议设计与单元测试均独立原创编写，**未复制或搬运任何第三方项目的源码文件**。在架构设计阶段，我们调研并参考了以下开源模组、学术项目与官方文档的核心思想与技术规范，特此完整列出并说明借鉴之处与原创差异：

---

## 1. 服务端假人（Fake Player）机制参考

### Fabric Carpet (`gnembon/fabric-carpet`)
- **项目地址**: https://github.com/gnembon/fabric-carpet
- **参考文件/概念**:
  - `carpet.patches.EntityPlayerMPFake`（服务端 `ServerPlayerEntity` 子类化，借由虚拟连接注入 `PlayerManager` 使服务器将其视为真实玩家）
  - `carpet.helpers.EntityPlayerActionPack`（在无客户端键盘输入的情况下，于服务端 Tick 驱动玩家动作的思路）
- **本项目的原创实现与差异**:
  - SynapsePlayer 独立实现了基于 Netty `EmbeddedChannel` 的 `VirtualClientConnection` 与无保活超时踢出的 `VirtualPlayNetworkHandler`，不依赖 Mixin 修改原版网络类。
  - 没有照搬 Carpet 面向红石/挂机农场的手动按键宏系统，而是独立编写了完整的服务端具身物理与交互控制器 `AiBodyController`（结合真实 `Entity.move` 碰撞、摔落伤害、挖掘进度广播、最优工具/武器切换、进食与掉落物拾取动画）。

---

## 2. Minecraft 原生大模型玩家模组参考

### mc_aiplayer (`zoyluoblue/mc_aiplayer`)
- **项目地址**: https://github.com/zoyluoblue/mc_aiplayer
- **参考概念**:
  - 将大模型直接集成在 Fabric 服务端模组内，不依赖外部 Python/Node.js 机器人框架。
  - 将“大语言模型高层意图决策”与“确定性游戏任务状态机执行”解耦，避免让 LLM 直接高频输出底层按键。

### AI-Player (`shasankp000/AI-Player`)
- **项目地址**: https://github.com/shasankp000/AI-Player
- **参考概念**:
  - 支持通过标准 OpenAI 兼容协议接入云端模型（OpenAI、DeepSeek 等）与本地模型（Ollama、LM Studio），提供人设定制（Persona）与单人/多人陪伴体验。

### MCAA — Minecraft AI Agent (`ENA-QWQ/MCAA`)
- **项目地址**: https://github.com/ENA-QWQ/MCAA
- **参考概念**:
  - 通过聊天关键词（如 `@` 提及）触发 AI 响应并支持多 AI 角色协同的交互体验。

- **本项目的原创实现与差异**:
  - 独立设计了 **快/慢双回路仲裁架构**：20 TPS 的零延迟生存本能层（`SurvivalReflexEngine`：岩浆/火焰避险、溺水上浮、近身防卫与残血撤退、反射进食）叠加异步慢思考层（`SynapseAgent` + `OpenAiCompatibleClient`），并在主线程通过 `AtomicReference` 安全交接异步推理结果。
  - 不使用嵌入式 JavaScript/Rhino 执行任意脚本（避免安全沙箱复杂度与脚本幻觉），改为类型安全的 Java 确定性技能体系（`SkillFactory` + 11 个技能模块）及直接查询 Minecraft 实时 `RecipeManager` 的事务式合成器（`RecipeCraftingService`）。
  - 自研 `DirectiveParser` 同时兼容 OpenAI 原生 `tool_calls`、Markdown 代码块 JSON 与纯文本回退，并对不支持 `tools` 参数的本地推理服务端实现 HTTP 400 自动降级。

---

## 3. 具身智能体（Embodied Agent）研究与跨生态参考

### Voyager (`MineDojo/Voyager`, NVIDIA / Caltech)
- **项目地址**: https://github.com/MineDojo/Voyager
- **参考论文**: *Voyager: An Open-Ended Embodied Agent with Large Language Models* (Wang et al., 2023)
- **参考概念**:
  - “环境结构化观测 → 计划生成 → 技能执行 → 失败/成功反馈写入记忆并触发再规划”的具身闭环思想。

### Mindcraft (`mindcraft-bots/mindcraft`)
- **项目地址**: https://github.com/mindcraft-bots/mindcraft
- **参考概念**:
  - 自然语言对话驱动的 Minecraft 生存队友交互范式（跟随、采集、合成、分享物品、庇护所建造）。

### Minecraft Bedrock Script API (`@minecraft/server-gametest` SimulatedPlayer)
- **官方文档**: https://learn.microsoft.com/minecraft/creator/scriptapi/
- **参考与选型评估**:
  - 在方案设计阶段对比了基岩版 `SimulatedPlayer` + `@minecraft/server-net` 方案；鉴于基岩版 `@minecraft/server-net` 仅限专用服务端（BDS）可用且 Beta API 跨版本变动较大，最终选用 **Java 版 Fabric 1.20.1** 以兼顾单人集成服务器与多人服务器，并能直接本地编译打包与自动化单元测试。

---

## 4. 官方开发模板与 API 文档

### Fabric Example Mod & Fabric Documentation
- **项目/文档地址**:
  - https://github.com/FabricMC/fabric-example-mod
  - https://github.com/FabricMC/fabric
  - https://docs.fabricmc.net/
- **参考文件/内容**:
  - `build.gradle`、`settings.gradle`、`gradle.properties` 中的 Fabric Loom 1.7 与 Yarn 1.20.1 映射配置约定。
  - `fabric.mod.json` 元数据规范。
  - Fabric API 生命周期与事件回调（`CommandRegistrationCallback`、`ServerTickEvents`、`ServerMessageEvents`、`ServerLifecycleEvents`）。

### OpenAI Chat Completions & Function Calling API Specification
- **官方文档**: https://platform.openai.com/docs/api-reference/chat
- **参考内容**:
  - 标准 `/v1/chat/completions` 请求体、`messages`、`tools` 与 `tool_calls` 响应协议规范，从而确保与 DeepSeek、Ollama、Qwen/DashScope、LM Studio 等主流服务兼容。
