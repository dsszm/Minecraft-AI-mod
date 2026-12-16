# Security Policy / 安全策略

## API 密钥安全提示

- 模组在运行后会自动生成本地配置文件 `config/synapseplayer.json`，**切勿将包含真实 `apiKey` 的配置文件上传至 GitHub、群聊或公开网盘**。
- 推荐使用系统环境变量 `SYNAPSE_API_KEY` 或 `OPENAI_API_KEY` 注入密钥，或在本地通过 Ollama 运行开源模型（无需 API 密钥）。
- 在提交 Issue 日志（`logs/latest.log`）前，请务必检查并打码任何可能出现的密钥或个人敏感信息。
- 网络同步数据包 `S2C_SYNC_STATE` 仅下发脱敏后的密钥摘要（如 `sk-1...abcd`），不会把服务端保存的原始密钥明文广播给客户端。

## 安全漏洞反馈

如果你发现权限绕过（例如非 OP 玩家可通过数据包操控服务器 AI）、命令注入或密钥泄露风险，请不要在公开 Issue 中直接披露利用细节，请通过 GitHub Security Advisory（Private Vulnerability Reporting）联系仓库维护者。
