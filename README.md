# SynapsePlayer（灵犀玩家）

**简体中文** | [English](./README_EN.md) | [Forge 1.20.1 分支](../../tree/forge-1.20.1)

[![Minecraft 1.20.1](https://img.shields.io/badge/Minecraft-1.20.1-62B47A?logo=minecraft)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/Loader-Fabric-DBC09E)](https://fabricmc.net/)
[![Forge](https://img.shields.io/badge/Loader-Forge%2047.2%2B-3F51B5)](../../tree/forge-1.20.1)
[![Java 17](https://img.shields.io/badge/Java-17-orange)](https://adoptium.net/)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](./LICENSE)

> **多加载器支持**：当前 `main` 分支为 **Fabric 1.20.1** 版本；**Forge 1.20.1** 版本位于 [`forge-1.20.1`](../../tree/forge-1.20.1) 分支，两者的成品 JAR 均可在 [Releases](../../releases) 中下载。

一个从零原创编写的 **Minecraft Java 版 1.20.1 Fabric 模组**，可将任意 **OpenAI 兼容大语言模型**（DeepSeek、本地 Ollama、OpenAI、通义千问、LM Studio、硅基流动等）直接接入游戏，使其成为一名拥有真实背包、血量、饥饿度、Tab 列表身份、物理移动与生存技能的 **AI 玩家队友**，并内置**游戏内图形化控制面板（按 `K` 键打开）**。

> 无需运行外部 Node.js / Python 机器人进程，**单人世界与多人专用服务器开箱即用**。

---

## 系统架构

```mermaid
flowchart LR
    Player["人类玩家 (聊天 / K键面板 / 指令)"] --> Net["Fabric 双端同步 & 指令层"]
    Net --> Agent["SynapseAgent 双回路大脑"]
    subgraph Fast["快回路 (20 TPS · 零延迟)"]
        Reflex["SurvivalReflexEngine 生存本能"]
        Skills["11项确定性技能 & 3D A* 寻路"]
    end
    subgraph Slow["慢回路 (异步 HTTP · 不卡主线程)"]
        Scanner["WorldPerceptionScanner 环境快照"]
        LLM["OpenAiCompatibleClient (DeepSeek / Ollama / OpenAI)"]
        Parser["DirectiveParser (tool_calls / JSON / <think>过滤)"]
    end
    Agent --> Reflex
    Agent --> Skills
    Agent --> Scanner --> LLM --> Parser --> Agent
    Reflex --> Body["SynapseServerPlayer & AiBodyController"]
    Skills --> Body
```

---

## 核心功能特点

1. **原生图形化控制面板（按 `K` 键或输入 `/ai gui` 打开）**
   - **伙伴管理页**：一键召唤/移除 AI 玩家、实时查看坐标/血量/饱食度/思考内容/错误信息、回车发消息对话、实时编辑性格人设，内置 **8 个免打字快捷按钮**（`跟随我`、`去砍树`、`挖石头`、`建庇护所`、`切换模式`、`停止行动`、`传送过来`、`移除 AI`）。
   - **API 设置页**：内置 **DeepSeek / DeepSeek-R1 / 本地 Ollama / OpenAI / 通义千问** 一键预设，以及 **「⚡ 测试 API 连接」** 实时连通性与耗时检测。
2. **真实服务端虚拟玩家内核 (`dev.synapseplayer.entity`)**
   - `SynapseServerPlayer` 继承 `ServerPlayerEntity`，通过基于 Netty `EmbeddedChannel` 的 `VirtualClientConnection` 与 `VirtualPlayNetworkHandler` 注册进原版 `PlayerManager`。
   - `AiBodyController` 在服务端驱动真实重力、行走/疾跑/跳跃、涉水游泳、摔落伤害、方块挖掘进度与自动换工具、方块放置、近战攻速冷却、进食与掉落物拾取。
3. **有界 3D A* 寻路与结构化感知 (`dev.synapseplayer.navigation` & `dev.synapseplayer.perception`)**
   - `VoxelPathfinder` 专为 2 格高玩家设计：支持防挤角对角行走、1 格爬升、1–3 格安全下落、涉水、避开岩浆/火焰/仙人掌，以及节点预算截断下的部分路径推进。
   - `WorldPerceptionScanner` 使用零 GC 游标扫描周边实体与关键方块，输出低 Token 高信号的环境快照。
4. **快慢双回路 AI 决策 (`dev.synapseplayer.brain`)**
   - **快回路（20 TPS）**：岩浆/着火逃离、溺水上浮、敌对怪物追踪反击/残血撤退、反射进食（不会在被人类队友轻打时盲目攻击队友）。
   - **慢回路（异步 HTTP）**：基于 Java 17 内置 `HttpClient`（支持单人切换存档自动恢复线程池），同时兼容 OpenAI 原生 `tool_calls`、JSON 代码块回退与 `<think>...</think>` 思维链过滤。
5. **确定性玩家技能与实时配方合成 (`dev.synapseplayer.skills`)**
   - 内置 11 种技能：采集挖矿、真实 `RecipeManager` 合成（缺工作台时自动寻路或放置随身工作台）、方块放置、5×5×3 生存庇护所建造、移动、跟随、战斗、进食、给玩家递送物品、探索与观察。默认保护玩家箱子、床、熔炉、信标与刷怪笼。

---

## 安装要求与步骤

- **Minecraft**: `1.20.1` (Java Edition)
- **Java**: `JDK / JRE 17+`
- **模组加载器**: [Fabric Loader](https://fabricmc.net/) `>= 0.15.0`
- **前置模组**: [Fabric API](https://modrinth.com/mod/fabric-api) (`1.20.1` 对应版本)

1. 从 [Releases](../../releases) 下载最新 `synapseplayer-1.1.0.jar`（或自行执行 `./gradlew build` 编译，位于 `build/libs/synapseplayer-1.1.0.jar`）。
2. 将 `synapseplayer-1.1.0.jar` 与 `fabric-api` 放入 Minecraft 1.20.1 Fabric 版本的 `mods/` 文件夹。
3. 进入任意世界，按 **`K` 键** 打开控制面板：
   - 切换到 **「API设置」**，点击你的服务商预设（如 `DeepSeek` 或 `本地Ollama`），填入 API Key，点 **「✔ 保存配置」**，再点 **「⚡ 测试 API 连接」** 确认连通。
   - 切回 **「伙伴管理」**，点 **「+ 召唤 AI」**，即可开始互动！

> 配置文件示例参见 [docs/config.example.json](./docs/config.example.json)（运行时自动生成于 `config/synapseplayer.json`）。也支持通过系统环境变量 `SYNAPSE_API_KEY` 或 `OPENAI_API_KEY` 提供密钥，避免明文保存。

---

## 常用指令与聊天互动

除了按 **`K` 键** 使用图形面板，也可使用 `/ai`（别名 `/synapse`）指令或在聊天栏直接对话：

| 指令 | 说明 |
| --- | --- |
| `/ai gui` | 打开图形化控制面板（等同按 `K` 键） |
| `/ai spawn <名字> [autonomous\|assistant\|passive]` | 在你面前召唤一名 AI 玩家 |
| `/ai remove <名字>` | 移除指定 AI 玩家 |
| `/ai list` / `/ai status <名字>` | 查看在线 AI 列表或详细思考与错误状态 |
| `/ai ask <名字> <内容>` | 向 AI 发送指令或对话 |
| `/ai mode <名字> <模式>` / `/ai persona <名字> <人设>` | 切换模式或性格人设 |
| `/ai stop <名字>` | 中止当前任务 |
| `/ai config show\|reload\|set <键> <值>` | 查看、重载或热更新配置 |

- **自然聊天**：单名 AI 在你 48 格内时直接打字即可对话；多名 AI 在线时可用 `@名字` 或 `@all` 呼叫。

---

## 本地编译与测试

```bash
# Windows
.\gradlew.bat build

# Linux / macOS
./gradlew build
```

## 更多文档

- 更新日志：[CHANGELOG.md](./CHANGELOG.md)
- 贡献指南：[CONTRIBUTING.md](./CONTRIBUTING.md)
- 行为准则：[CODE_OF_CONDUCT.md](./CODE_OF_CONDUCT.md)
- 安全策略：[SECURITY.md](./SECURITY.md)
- 使用条款：[TERMS_OF_USE.md](./TERMS_OF_USE.md)
- 隐私政策：[PRIVACY.md](./PRIVACY.md)
- 法律风险与免责声明：[DISCLAIMER.md](./DISCLAIMER.md)
- 第三方声明与商标通知：[NOTICE.md](./NOTICE.md)
- 参考致谢与原创声明：[REFERENCES.md](./REFERENCES.md)
- 开源协议：[MIT License](./LICENSE)

## ⚠️ 法律风险与免责声明

- **非官方声明**：本项目为独立开源模组，**非官方 Minecraft 产品，未获得 Mojang 或 Microsoft 批准或关联**（NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT）。
- **使用与存档风险**：软件按 [MIT License](./LICENSE)“现状（AS IS）”提供，不提供任何明示或暗示担保；请在使用前备份存档，因使用导致的存档损坏或数据丢失风险由使用者自行承担。
- **第三方 API 费用与隐私风险**：接入云端大模型会产生第三方 API 费用（请在服务商后台设置限额）；游戏聊天与环境摘要会发送至您配置的 API 接口，请勿在聊天中输入敏感信息或泄露 API Key，并自行遵守相关法律法规与服务商条款。
- **AI 内容与服务器合规**：AI 发言与行为由所接入模型生成，不代表作者立场；请仅在单人世界或已获服主明确授权的多人服务器中使用，禁止用于违反服务器规则的自动化/破坏行为。
- **AI 内容安全**：模组不对 AI 输出做内容过滤，输出内容取决于所配置的模型与人设；未成年人使用时建议由监护人陪同（详见 [DISCLAIMER.md](./DISCLAIMER.md) 第四条）。
- 完整条款、隐私政策（[PRIVACY.md](./PRIVACY.md)）、使用条款（[TERMS_OF_USE.md](./TERMS_OF_USE.md)）、第三方声明（[NOTICE.md](./NOTICE.md)）及侵权通知处理方式请查阅 **[DISCLAIMER.md](./DISCLAIMER.md)**。

## 联系方式

有需要或版权/合规相关事宜请联系：[dashuaishizhimao@qq.com](mailto:dashuaishizhimao@qq.com)
