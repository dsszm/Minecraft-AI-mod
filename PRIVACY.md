# 隐私政策 / Privacy Policy

> 最后更新：2026 年 12 月 16 日。本政策随仓库发布，适用于所有相关版本。

**SynapsePlayer（灵犀玩家）** 是运行在您设备上的本地模组。**本模组及开发者不收集、不存储、不上传任何数据；除您主动配置的第三方服务外，数据不会离开您的设备。**

## 第一条 定义

1. **本模组**：本仓库发布的 SynapsePlayer 模组及其文档。**使用者**：安装、运行或操作本模组的个人（含服务器管理员）。
2. **第三方模型服务商**：使用者自行选择配置的云端模型服务商（OpenAI、DeepSeek、通义千问等）或本地模型服务（Ollama、LM Studio 等）。
3. **个人信息**：聊天中可能出现的真实姓名、账号、联系方式等可识别信息。**环境摘要**：为生成 AI 回复在本地读取的游戏状态信息（方块、实体、坐标、血量等）。

## 第二条 处理原则

1. **零遥测**：无统计埋点、广告、账户系统或上报逻辑。
2. **开发者无接触**：开发者无法看到您的聊天内容、环境摘要或 API 密钥。
3. **本地优先**：数据默认仅在本地处理；仅当您配置云端模型时才发往您指定的服务商。

## 第三条 本地处理的信息

| 类别 | 内容 | 用途 | 是否离开设备 |
| --- | --- | --- | --- |
| 聊天与指令 | 面板、聊天栏、`/ai` 指令输入 | 驱动 AI 回复与决策 | 仅云端模型时发往您指定的服务商 |
| 环境摘要 | 附近方块/实体/坐标/血量/饥饿度 | AI 感知环境 | 同上 |
| 配置 | `config/synapseplayer.json`（含 API Key）、环境变量 | 调用模型接口、功能开关 | 不离开设备；仅密钥脱敏摘要（如 `sk-1...abcd`）同步给客户端 |
| 日志 | `logs/latest.log` | 排查故障 | 不自动上传；仅在您提交 Issue 时由您提供 |

> 请勿在聊天中输入真实姓名、密码、证件号、支付信息等敏感内容。

## 第四条 第三方模型服务商

1. 配置云端模型时，聊天与环境摘要由**您的设备**直接经 HTTPS/HTTP 发往**您填写的 API 地址**；开发者不是该传输的当事方，不接触、不转存该数据。
2. 服务商对数据的处理遵循其自身隐私政策与服务条款；数据出境受限的地区请改用本地模型。
3. 使用本地模型时数据不离开您的设备，本条不适用。

## 第五条 API 密钥

1. 密钥仅存于本地 `config/synapseplayer.json` 或环境变量 `SYNAPSE_API_KEY` / `OPENAI_API_KEY`。
2. 模组不上传密钥；同步包（`S2C_SYNC_STATE`）仅下发脱敏摘要（见 [SECURITY.md](./SECURITY.md)）。
3. 请勿将含真实密钥的配置上传至公开平台；密钥泄露造成的损失由使用者自行承担。

## 第六条 未成年人

1. 本模组无账户体系，不主动收集身份信息。
2. 本模组**不对 AI 生成内容做过滤**（见 [DISCLAIMER.md](./DISCLAIMER.md) 第四条）；监护人应监督未成年人使用，包括 API 费用与对话内容，并遵守服务商的年龄要求。

## 第七条 您的权利

1. 随时卸载/删除本模组，停止一切处理；2. 删除 `config/synapseplayer.json` 清除密钥与设置；3. 改用本地模型避免数据出境；4. 关闭 AI 功能、自主模式（`autonomous`）或破坏性行为（`allowDestructiveActions`）；5. 对已发往服务商的数据行使权利，请直接联系该服务商。

## 第八条 保留、更新与联系

1. 开发者不在任何服务器保留用户数据；服务商保留期限按其政策。
2. 本政策可能随更新调整，重大变更在 [CHANGELOG.md](./CHANGELOG.md) 提示；继续使用视为接受更新。
3. 联系：[dashuaishizhimao@qq.com](mailto:dashuaishizhimao@qq.com) · Issues：https://github.com/dsszm/Minecraft-AI-mod/issues

---

# English Version

## Privacy Policy — SynapsePlayer

**Last updated: December 16, 2026.** Published with the repository and applies to all related versions.

**SynapsePlayer** is a local mod running on your device. **The Mod and its developers collect, store, and upload nothing; no data leaves your device except to third-party services you configure.**

### Article 1 — Definitions

1. **The Mod**: the SynapsePlayer mod and documentation in this repository. **User**: the person installing, running, or operating the Mod (including server administrators).
2. **Third-Party Model Provider**: a cloud model provider the User chooses and configures (OpenAI, DeepSeek, Qwen, etc.) or a local model service (Ollama, LM Studio, etc.).
3. **Personal Information**: identifying information that may appear in chat (real names, accounts, contacts). **Environment Summary**: game-state information read locally to generate AI responses (blocks, entities, coordinates, health, etc.).

### Article 2 — Processing Principles

1. **Zero telemetry**: no analytics, ads, accounts, or reporting.
2. **No developer access**: developers cannot see your chats, environment summaries, or API keys.
3. **Local-first**: data is processed locally by default and sent only to your configured provider when a cloud model is used.

### Article 3 — Locally Processed Information

| Category | Content | Purpose | Leaves device? |
| --- | --- | --- | --- |
| Chat & commands | GUI, chat bar, `/ai` commands | Drive AI replies and decisions | Only to your configured provider with a cloud model |
| Environment summary | Nearby blocks/entities/coordinates/health/hunger | AI environment awareness | Same as above |
| Configuration | `config/synapseplayer.json` (incl. API key), env vars | Call APIs, toggle features | Never; only masked key digests (e.g. `sk-1...abcd`) are synced |
| Logs | `logs/latest.log` | Troubleshooting | Never auto-uploaded; only if you attach them to an Issue |

> Do not type real names, passwords, ID numbers, or payment details into game chat.

### Article 4 — Third-Party Model Providers

1. With a cloud model, chats and environment summaries are sent **directly from your device** over HTTPS/HTTP to the endpoint **you entered**; the developers are not a party to that transmission and never see or store the data.
2. Providers handle data under their own privacy policies and terms; where cross-border transfers are restricted, use a local model instead.
3. With local models, data never leaves your device, and this Article does not apply.

### Article 5 — API Keys

1. Keys are stored only in your local `config/synapseplayer.json` or the `SYNAPSE_API_KEY` / `OPENAI_API_KEY` environment variables.
2. The Mod never uploads keys; sync packets (`S2C_SYNC_STATE`) carry only masked digests (see [SECURITY.md](./SECURITY.md)).
3. Do not upload config files containing real keys to public platforms; losses from leaked keys are borne by the User.

### Article 6 — Minors

1. The Mod has no account system and does not actively collect identity information.
2. The Mod **does not filter AI-generated content** (see [DISCLAIMER.md](./DISCLAIMER.md), Article 4); guardians should supervise minors' use, including API costs and conversations, and comply with providers' age requirements.

### Article 7 — Your Rights

1. Uninstall the Mod at any time to stop all processing; 2. delete `config/synapseplayer.json` to erase keys and settings; 3. switch to a local model to avoid data leaving your device; 4. disable AI features, autonomous mode (`autonomous`), or destructive actions (`allowDestructiveActions`); 5. exercise rights over provider-held data directly with that provider.

### Article 8 — Retention, Updates, Contact

1. The developers retain no user data on any server; provider retention follows their policies.
2. This policy may be updated; material changes are noted in [CHANGELOG.md](./CHANGELOG.md). Continued use means acceptance of updates.
3. Contact: [dashuaishizhimao@qq.com](mailto:dashuaishizhimao@qq.com) · Issues: https://github.com/dsszm/Minecraft-AI-mod/issues
