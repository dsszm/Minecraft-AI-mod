# Changelog / 更新日志

All notable changes to **SynapsePlayer（灵犀玩家）** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/).

## [1.1.0] - 2026-12-16

### Added
- **图形化控制面板 (`SynapseControlScreen`)**：游戏内按 `K` 键（可在按键设置中自定义）或输入 `/ai gui` 打开，无需记忆繁琐指令。
  - **伙伴管理标签页**：支持一键召唤/移除 AI、实时查看坐标/血量/饱食度/思考内容/报错信息、回车发送对话指令、实时修改性格人设，以及 8 个免打字快捷动作按钮（跟随我、去砍树、挖石头、建庇护所、切换模式、停止行动、传送过来、移除 AI）。
  - **API 设置标签页**：内置 DeepSeek、DeepSeek-R1、本地 Ollama、OpenAI、通义千问 5 个一键预设，以及 **「⚡ 测试 API 连接」** 实时连通性与耗时检测功能。
- **双端网络同步协议 (`SynapsePackets`)**：通过 Fabric Networking 支持单人世界与多人服务器的面板实时状态同步与 OP 权限校验。
- **推理模型兼容**：`DirectiveParser` 自动过滤 DeepSeek-R1 / Qwen3 等推理模型输出的 `<think>...</think>` 思维链标签，并在使用 `deepseek-reasoner` 时自动移除不兼容的 `tools`/`temperature` 参数。
- **多语言键位资源 & 模组图标**：新增 `zh_cn.json` / `en_us.json` 翻译文件及 128×128 像素风模组图标。

### Fixed
- **修复单人切换存档后 LLM 线程池失效 (`RejectedExecutionException`)**：`OpenAiCompatibleClient` 改为懒加载自恢复线程池，且 `SERVER_STOPPING` 不再永久销毁共享客户端；`SynapseAgent` 增加异常必释放锁与超时看门狗，彻底解决后台无调用记录的问题。
- **修复玩家轻打 AI 后持续朝固定方向乱打的问题**：`SurvivalReflexEngine` 区分人类队友与敌对怪物——面对人类队友时轻退并交由 LLM 自然聊天回应，面对敌对生物时每 Tick 实时转向追踪反击。
- **优化视角与移动同步时序**：将 AI 决策 Tick 移至 `SynapseServerPlayer.tick()` 中 `playerTick()` 之后、`tickPhysics()` 之前，消除 1-tick 输入延迟与朝向被覆盖问题。

## [1.0.0] - 2026-12-16

### Added
- 初始版本发布，支持 Minecraft Java 1.20.1 (Fabric)。
- 原创真实服务端虚拟玩家内核（`SynapseServerPlayer` + `VirtualClientConnection` + `AiBodyController`）。
- 有界 3D A* 体素寻路（`VoxelPathfinder`）与低 Token 世界感知扫描器（`WorldPerceptionScanner`）。
- 快慢双回路大脑架构（20 TPS 生存本能 + 异步 OpenAI 兼容 LLM 决策）与 11 项确定性生存技能。
- 完整的 `/ai`（别名 `/synapse`）Brigadier 指令系统与 JUnit 5 单元测试。
