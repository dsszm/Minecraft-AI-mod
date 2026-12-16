# 隐私政策 / Privacy Policy

**SynapsePlayer（灵犀玩家）** 是运行在您自己设备上的本地模组。本政策说明本项目如何处理数据——核心原则是：**本项目不收集、不存储、不上传任何数据给作者**。

This mod runs locally on your own device. This policy explains our data handling principles, summarized as: **the project itself collects, stores, and uploads nothing to the authors**.

---

## 一、我们（作者与贡献者）不收集数据

- 本项目**不含任何遥测、统计埋点、广告 SDK、账户系统或联网上报逻辑**。作者与贡献者无法看到您何时、何地、如何使用本模组。
- 您在 GitHub 上的浏览、下载与 Star 等行为由 GitHub 平台自行统计，遵循 [GitHub 隐私声明](https://docs.github.com/en/site-policy/privacy-policies/github-privacy-statement)，与本项目无关。

## 二、本地处理的数据

模组在您的设备上**本地**读取以下信息，仅用于生成 AI 回复与游戏内决策，**不离开您的设备**（除非您配置了云端模型，见下节）：

- 您（或服务器管理员）通过控制面板、指令或聊天栏输入的消息；
- AI 玩家附近的游戏环境摘要：方块、实体、坐标、血量/饥饿度等状态信息；
- 配置文件（含您的 API Key，见第四节）。

## 三、发送给第三方大模型服务商的数据

当您配置**云端**大模型（如 OpenAI、DeepSeek、通义千问、硅基流动等）时：

- 上述聊天消息与环境摘要将经 **HTTPS/HTTP** 发送至**您自行填写的 API 地址**；
- 这些数据由**第三方服务商**接收与处理，受该服务商的隐私政策与服务条款约束。**本项目作者无法接触这些数据**；
- 如您对隐私有更高要求，请使用**本地模型**（如 Ollama、LM Studio）——此时所有数据始终留在您的设备上。

## 四、API 密钥的保管

- API Key 仅保存在您设备本地的配置文件（`config/synapseplayer.json`）或环境变量（`SYNAPSE_API_KEY` / `OPENAI_API_KEY`）中；
- 模组**不会**将密钥上传至任何作者方服务器；网络同步数据包仅下发脱敏摘要（如 `sk-1...abcd`），原始密钥绝不明文广播；
- 请勿把含真实密钥的配置文件上传至 GitHub、群聊或公开网盘。密钥泄露造成的损失由使用者自行承担（详见 [DISCLAIMER.md](./DISCLAIMER.md)）。

## 五、未成年人提示

- Minecraft 玩家中包含未成年人。本模组本身不设置账户、不收集身份信息，但第三方大模型服务商可能设有最低年龄要求或使用限制；
- 未成年人的监护人或家长应了解并监督其使用行为（包括可能产生的 API 费用与聊天内容），并帮助其遵守服务商条款。

## 六、您的权利与控制

- 您可以随时**卸载/删除模组**，即彻底停止一切数据处理；
- 您可以随时切换为**本地模型**，或删除本地配置文件 `config/synapseplayer.json` 清除已保存的密钥与设置；
- 您可以在配置中关闭 AI 功能、限制自主模式与破坏性行为（`allowDestructiveActions`）。

## 七、数据保留

- 本项目**不在任何服务器上保留任何用户数据**；
- 发送给第三方服务商的数据，其保留期限遵循该服务商自身的隐私政策，请向服务商查询。

## 八、政策更新与联系

- 本政策随项目更新可能调整，重大变更将在 [CHANGELOG.md](./CHANGELOG.md) 中说明；
- 如有隐私相关问题，请联系：**[dashuaishizhimao@qq.com](mailto:dashuaishizhimao@qq.com)**。

---

## English Summary

- **No data collection by the authors**: no telemetry, analytics, ads, accounts, or phoning home.
- **Local processing**: chat input and summarized world context are processed on your device.
- **Third-party LLMs**: if you configure a cloud model (OpenAI, DeepSeek, Qwen, etc.), chat messages and environment summaries are sent over HTTPS/HTTP to the endpoint *you* configured, governed by that provider's privacy policy. Use local models (Ollama / LM Studio) to keep all data on-device.
- **API keys**: stored only in your local config file or environment variables; never uploaded by the mod; only masked digests are synced to clients.
- **Minors**: the mod collects no identity data, but guardians should supervise minors' use of third-party model services.
- **Your control**: uninstall the mod or delete `config/synapseplayer.json` at any time; disable AI features in settings.
- **Retention**: the project retains no user data on any server; third-party retention follows each provider's policy.
- **Contact**: [dashuaishizhimao@qq.com](mailto:dashuaishizhimao@qq.com).
