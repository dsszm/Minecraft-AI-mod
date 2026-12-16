# 隐私政策 / Privacy Policy

> 最后更新：2026 年 12 月 16 日。本政策随仓库发布，适用于与本政策一同分发或指向本政策的所有版本。

**SynapsePlayer（灵犀玩家）** 是一个运行在您自己的 Minecraft 客户端或服务器上的本地模组。本隐私政策说明本模组如何处理与您相关的信息。**核心原则一句话：本模组及开发者不收集、不存储、不上传任何数据；除您主动配置的第三方服务外，您的数据不会离开您的设备。**

---

## 第一条 定义

1. **本模组**：指本仓库发布的 SynapsePlayer（灵犀玩家）模组及其文档。
2. **使用者**：安装、运行或操作本模组的自然人（包括服务器管理员）。
3. **第三方模型服务商**：使用者自行选择并配置的、提供大语言模型接口的服务商（如 OpenAI、DeepSeek、通义千问、硅基流动等），或使用者自行部署的本地模型服务（如 Ollama、LM Studio）。
4. **个人信息**：以电子或其他方式记录的、与已识别或可识别的自然人有关的各种信息，例如聊天中出现的真实姓名、账号、联系方式等。
5. **环境摘要**：本模组为生成 AI 回复而在本地读取并汇总的游戏状态信息，包括附近方块、实体、坐标、生命值、饥饿度等。

## 第二条 处理原则（我们的承诺）

1. **零遥测**：本模组不含任何统计埋点、广告组件、账户系统，也不存在向开发者服务器的联网上报逻辑。
2. **开发者无接触**：开发者无法看到您何时、何地、如何使用本模组，也无法访问您的聊天内容、环境摘要或 API 密钥。
3. **本地优先**：所有游戏数据默认仅在您的设备上本地处理；只有您主动配置云端模型时，相关数据才会发往您指定的服务商。
4. **您自担选择**：是否接入云端模型、接入哪一家服务商，完全由您自行决定；由此产生的数据处理受该服务商政策的约束。

## 第三条 本地处理的信息

| 信息类别 | 具体内容 | 处理目的 | 是否离开设备 |
| --- | --- | --- | --- |
| 聊天与指令输入 | 控制面板、聊天栏、`/ai` 指令输入的内容 | 驱动 AI 玩家回复与决策 | 仅当配置云端模型时，发往您自行指定的服务商 |
| 环境摘要 | 附近方块/实体/坐标/血量/饥饿度等 | 让 AI 感知环境并行动 | 同上 |
| 配置信息 | 含 API Key 的 `config/synapseplayer.json`、环境变量 | 调用模型接口、控制功能开关 | 不离开设备；仅密钥脱敏摘要（如 `sk-1...abcd`）经网络同步给客户端 |
| 游戏日志 | `logs/latest.log` | 排查故障 | 不自动上传；仅在您主动提交 Issue 时由您选择是否提供 |

> **提示**：聊天栏输入可能包含个人信息。请勿在游戏中输入真实姓名、密码、证件号码、支付信息等敏感内容（另见 [DISCLAIMER.md](./DISCLAIMER.md) 第三条）。

## 第四条 第三方模型服务商的数据处理

1. 当您配置云端模型时，聊天消息与环境摘要将直接由**您的设备**经 HTTPS/HTTP 发送至**您自行填写的 API 地址**。该传输的双方是您与该服务商；**开发者不是该数据传输的当事方，不参与、不接触、不转存该等数据。**
2. 第三方服务商对数据的收集、使用、存储与跨境传输遵循**其自身的隐私政策与服务条款**，建议您在使用前阅读并确认。如果您所在地区对数据出境有限制，请改用本地模型。
3. 使用本地模型（Ollama、LM Studio 等）时，数据不会离开您的设备，本条关于第三方传输的内容不适用。

## 第五条 API 密钥的安全

1. API Key 仅保存在您设备本地的 `config/synapseplayer.json` 中，或通过环境变量 `SYNAPSE_API_KEY` / `OPENAI_API_KEY` 注入（推荐后者，可避免明文落盘）。
2. 本模组不会将密钥上传至任何服务器；网络同步数据包（`S2C_SYNC_STATE`）仅下发脱敏摘要，原始密钥绝不明文广播（见 [SECURITY.md](./SECURITY.md)）。
3. 恳请不要将含真实密钥的配置文件上传至 GitHub、群聊或公开网盘；万一密钥泄露，由此产生的损失需要由使用者自行承担。

## 第六条 未成年人保护

1. 本模组不设置账户体系，不主动收集任何可识别个人身份的信息。
2. Minecraft 玩家中包含未成年人。建议监护人或家长了解并留意未成年人的使用情况，包括可能产生的第三方 API 费用与对话内容，并帮助其遵守相应服务商的年龄要求与服务条款。另外，本模组不对 AI 生成的内容进行过滤（见 [DISCLAIMER.md](./DISCLAIMER.md) 第四条），请结合实际情况决定是否让未成年人使用。

## 第七条 您的权利与选择

1. **停止使用**：随时卸载/删除本模组，即停止一切数据处理。
2. **删除数据**：删除本地配置文件 `config/synapseplayer.json` 即可清除已保存的密钥与设置；游戏日志可随时删除。
3. **切换本地模型**：将模型地址改为本地 Ollama / LM Studio 等服务，即可避免数据出境。
4. **限制行为**：通过配置关闭 AI 功能、关闭自主模式（`autonomous`）、关闭破坏性行为（`allowDestructiveActions`）等。
5. **对第三方数据的权利**：对已发送给第三方服务商的数据行使查阅、更正、删除等权利，应直接向该服务商提出。

## 第八条 数据保留与删除

1. 本模组及开发者不在任何服务器上保留任何用户数据（“零保留”）。
2. 第三方服务商的数据保留期限遵循其各自的政策；请向相应服务商查询。

## 第九条 政策更新

1. 本政策可能随模组更新而调整；更新后的政策将在本仓库中发布，重大变更将在 [CHANGELOG.md](./CHANGELOG.md) 中提示。
2. 政策更新后，如您继续使用本模组，视为您接受新的内容；若您不认同，可以选择停止使用并删除本模组。

## 第十条 联系我们

对本政策有任何疑问、投诉或建议，请通过以下方式联系：

- 邮箱：[dashuaishizhimao@qq.com](mailto:dashuaishizhimao@qq.com)
- GitHub Issues：https://github.com/dsszm/Minecraft-AI-mod/issues

---

# English Version

## Privacy Policy — SynapsePlayer

**Last updated: December 16, 2026.** This policy is published with the repository and applies to all versions distributed with or referencing it.

**SynapsePlayer** is a local mod that runs inside your own Minecraft client or server. This policy explains how the mod handles information related to you. **In one sentence: the mod and its developers collect, store, and upload nothing; no data leaves your device unless you configure a third-party service yourself.**

### Article 1 — Definitions

1. **The Mod**: the SynapsePlayer mod and its documentation distributed from this repository.
2. **User**: the person installing, running, or operating the mod (including server administrators).
3. **Third-Party Model Provider**: a provider of LLM API services that the user chooses and configures (e.g. OpenAI, DeepSeek, Qwen, SiliconFlow), or a self-hosted local model service (e.g. Ollama, LM Studio).
4. **Personal Information**: information relating to an identified or identifiable natural person, such as real names, accounts, or contact details that may appear in chat.
5. **Environment Summary**: game-state information read and summarized locally to generate AI responses (nearby blocks, entities, coordinates, health, hunger, etc.).

### Article 2 — Processing Principles (Our Commitments)

1. **Zero telemetry**: the mod contains no analytics, ads, accounts, or reporting to developer servers.
2. **No developer access**: developers cannot see when, where, or how you use the mod, nor your chats, environment summaries, or API keys.
3. **Local-first**: all game data is processed on your device by default; data leaves your device only if you configure a cloud model.
4. **Your choice**: whether and which provider to use is entirely your decision; resulting processing is governed by that provider's policies.

### Article 3 — Locally Processed Information

| Category | Content | Purpose | Leaves device? |
| --- | --- | --- | --- |
| Chat & commands | GUI panel, chat bar, and `/ai` command input | Drive AI replies and decisions | Only to your configured provider when a cloud model is used |
| Environment summary | Nearby blocks/entities/coordinates/health/hunger | Give the AI environmental awareness | Same as above |
| Configuration | `config/synapseplayer.json` incl. API key, environment variables | Call model APIs, toggle features | Never; only masked key digests (e.g. `sk-1...abcd`) are synced to clients |
| Game logs | `logs/latest.log` | Troubleshooting | Never auto-uploaded; shared only if you attach them to an Issue |

> **Note**: chat input may contain personal information. Do not type real names, passwords, ID numbers, or payment details into game chat (see also [DISCLAIMER.md](./DISCLAIMER.md), Article 3).

### Article 4 — Processing by Third-Party Model Providers

1. With a cloud model configured, chat messages and environment summaries are sent **directly from your device** over HTTPS/HTTP to the API endpoint **you entered**. That transmission is between you and the provider; **the developers are not a party to it and never see, relay, or store that data.**
2. Providers collect, use, store, and transfer data under **their own privacy policies and terms of service** — read them before use. If your jurisdiction restricts cross-border data transfers, use a local model instead.
3. With a local model (Ollama, LM Studio, …), data never leaves your device, and this Article's third-party-transfer terms do not apply.

### Article 5 — API Key Security

1. Keys are stored only in your local `config/synapseplayer.json`, or injected via the `SYNAPSE_API_KEY` / `OPENAI_API_KEY` environment variables (recommended, avoids plaintext on disk).
2. The mod never uploads keys anywhere; sync packets (`S2C_SYNC_STATE`) carry only masked digests, never the raw key (see [SECURITY.md](./SECURITY.md)).
3. Please avoid uploading config files containing real keys to GitHub, chat groups, or public storage; if a key is leaked, resulting losses will need to be borne by the user.

### Article 6 — Minors

1. The mod has no account system and does not actively collect identifying information.
2. Minecraft's audience includes minors. Parents or guardians are encouraged to stay aware of minors' usage, including possible third-party API costs and conversation content, and to help them comply with the provider's age requirements and terms. Note that the Mod does not filter AI-generated content (see [DISCLAIMER.md](./DISCLAIMER.md), Article 4); please decide accordingly whether minors should use it.

### Article 7 — Your Rights and Choices

1. **Stop use**: uninstall the mod at any time to stop all processing.
2. **Delete data**: delete `config/synapseplayer.json` to erase saved keys and settings; logs are deletable at any time.
3. **Go local**: point the mod at a local Ollama / LM Studio endpoint to avoid data leaving your device.
4. **Limit behavior**: disable AI features, autonomous mode (`autonomous`), or destructive actions (`allowDestructiveActions`) in settings.
5. **Rights over provider-held data**: exercise access, correction, and deletion rights directly with the relevant provider.

### Article 8 — Retention and Deletion

1. The mod and its developers retain no user data on any server ("zero retention").
2. Provider retention periods follow each provider's own policy.

### Article 9 — Policy Updates

1. This policy may be updated alongside the mod; updates are published in this repository, with material changes noted in [CHANGELOG.md](./CHANGELOG.md).
2. Continuing to use the Mod after an update means you accept the new content; if you do not, you may choose to stop using and delete the Mod.

### Article 10 — Contact

- Email: [dashuaishizhimao@qq.com](mailto:dashuaishizhimao@qq.com)
- GitHub Issues: https://github.com/dsszm/Minecraft-AI-mod/issues
