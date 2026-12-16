# Contributing to SynapsePlayer / 贡献指南

欢迎为 **SynapsePlayer（灵犀玩家）** 提交 Issue 或 Pull Request！

## 原创性原则（重要）

本项目坚持 **100% 独立原创代码实现**：
- 允许参考开源社区的架构思路与官方文档；
- **请勿直接复制或搬运第三方模组源码**；
- 若新功能在设计阶段参考了外部开源项目或论文，请在 [REFERENCES.md](./REFERENCES.md) 中如实注明参考来源与原创差异。

## 贡献许可（重要）

向本项目提交 Issue、Pull Request 或其他贡献，即表示您同意：

- 您的贡献内容以本项目的 [MIT License](./LICENSE) 授权发布；
- 您保证所提交内容为您原创，或您有权以该许可授权，且不包含第三方专有代码；
- 如参考了外部开源项目，请在 [REFERENCES.md](./REFERENCES.md) 中如实注明。

## 开发环境准备

- **JDK**: Java 17 (推荐 Eclipse Temurin 17 或 Microsoft OpenJDK 17)
- **Minecraft**: 1.20.1 (Fabric Loom 1.7.4 + Yarn `1.20.1+build.10`)
- **IDE**: IntelliJ IDEA（安装 Minecraft Development 插件体验最佳）或 VS Code

## 本地构建与测试

```bash
# 运行全部编译、JUnit 5 单元测试并打包重映射 JAR
./gradlew build

# 仅运行单元测试
./gradlew test

# 在开发环境中直接启动 Minecraft 客户端调试
./gradlew runClient
```

## 代码规范

- 遵循项目根目录下的 `.editorconfig`（UTF-8、LF 换行、Java 使用 4 空格缩进）。
- **请不要将真实 API Key 写入任何源码、测试或示例配置文件中**。
- 所有纯逻辑模块（寻路、协议解析、记忆、配置、状态解析等）应与 Minecraft 运行时类解耦，并补充对应的 JUnit 5 单元测试。
- 客户端专用类（`Screen`、`KeyBinding`、`ClientPlayNetworking` 等）必须隔离在 `dev.synapseplayer.client` 包中，避免在专用服务端（Dedicated Server）上触发类加载崩溃。

## 提交 PR 流程

1. Fork 本仓库并从 `main` 创建特性分支（如 `feat/furnace-smelting-skill` 或 `fix/pathfinder-water`）。
2. 确保 `./gradlew build` 全部通过且无新增编译警告。
3. 提交 Pull Request 并按模板填写变更说明与测试结果。
