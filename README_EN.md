# SynapsePlayer

[简体中文](./README.md) | **English** | [Forge 1.20.1 Branch](../../tree/forge-1.20.1)

[![Minecraft 1.20.1](https://img.shields.io/badge/Minecraft-1.20.1-62B47A?logo=minecraft)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/Loader-Fabric-DBC09E)](https://fabricmc.net/)
[![Forge](https://img.shields.io/badge/Loader-Forge%2047.2%2B-3F51B5)](../../tree/forge-1.20.1)
[![Java 17](https://img.shields.io/badge/Java-17-orange)](https://adoptium.net/)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](./LICENSE)

> **Multi-Loader Support**: The `main` branch targets **Fabric 1.20.1**. The **Forge 1.20.1** port is available on the [`forge-1.20.1`](../../tree/forge-1.20.1) branch, with prebuilt JARs for both loaders in [Releases](../../releases).

**SynapsePlayer** is an original **Minecraft 1.20.1 Fabric mod** that brings any **OpenAI-compatible LLM** (DeepSeek, local Ollama, OpenAI, Qwen/DashScope, LM Studio, SiliconFlow, etc.) directly into your world as a genuine server-side player — complete with a native in-game GUI control panel, real 36-slot inventory, health/hunger physics, 3D A* pathfinding, crafting, building, combat, and natural chat.

> Zero external Node.js or Python bot processes required. Works out-of-the-box in both **Singleplayer** and **Multiplayer Dedicated Servers**.

---

## Highlights

- **In-Game Graphical Control Panel (Press `K` or `/ai gui`)**
  - **AI Players Tab**: One-click spawn/remove, live HP/hunger/coordinates/thought telemetry, chat & task input box, persona editor, and 8 instant action buttons (`Follow`, `Chop Wood`, `Mine Stone`, `Build Shelter`, `Switch Mode`, `Stop`, `Teleport Here`, `Remove`).
  - **API & Model Tab**: One-click presets for DeepSeek, DeepSeek-R1, local Ollama, OpenAI, and Qwen, plus a live **`Test API Connection`** button with latency & error diagnostics.
- **Genuine Server-Side Virtual Player Kernel (`dev.synapseplayer.entity`)**
  - Subclasses `ServerPlayerEntity` with a Netty `EmbeddedChannel` virtual connection and a dedicated server-side physics & motor controller (`AiBodyController`) supporting gravity, jumping, swimming, real block-breaking progress, auto-tool selection, melee cooldown combat, eating, and item pickup.
- **Dual-Loop Embodied Brain (`dev.synapseplayer.brain`)**
  - **Fast Reflex Layer (20 TPS, zero LLM latency)**: Escapes lava/fire, surfaces when drowning, defends against hostile mobs (without blindly punching friendly human teammates), retreats & eats at low HP.
  - **Slow Async Deliberative Layer**: Non-blocking Java 17 `HttpClient` supporting native OpenAI `tool_calls`, raw/fenced JSON fallback, and automatic `<think>...</think>` stripping for reasoning models (DeepSeek-R1, Qwen3).
- **Bounded 3D A* Voxel Pathfinder & Live Recipe Crafter**
  - Safely navigates ledges, 1–3 block drops, and water while avoiding lava/fire/cactus within a strict per-tick node budget.
  - Queries Minecraft's real `RecipeManager`, automatically walking to or placing a `crafting_table` for 3×3 recipes.

---

## Quick Start

1. Install **Fabric Loader (`>= 0.15.0`)** and **Fabric API (`1.20.1`)** for Minecraft `1.20.1`.
2. Download `synapseplayer-1.1.0.jar` from [Releases](../../releases) (or build it yourself with `./gradlew build`) and place it in `mods/`.
3. Launch the game, enter any world, and press **`K`**:
   - Open the **API Settings** tab, click a preset (e.g., `DeepSeek` or `Ollama`), enter your API key if needed, click **Save**, and click **Test API Connection**.
   - Switch to **AI Players**, click **+ Spawn AI**, and start playing together!

---

## Building From Source

```bash
./gradlew build
```

Built JARs are output to `build/libs/`. See [CHANGELOG.md](./CHANGELOG.md), [CONTRIBUTING.md](./CONTRIBUTING.md), [SECURITY.md](./SECURITY.md), [TERMS_OF_USE.md](./TERMS_OF_USE.md), [PRIVACY.md](./PRIVACY.md), [DISCLAIMER.md](./DISCLAIMER.md), [NOTICE.md](./NOTICE.md), [CODE_OF_CONDUCT.md](./CODE_OF_CONDUCT.md), and [REFERENCES.md](./REFERENCES.md) for more details.

## ⚠️ Legal Disclaimer & Risk Notice

- **Unofficial Mod**: NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
- **No Warranty**: Provided **"AS IS"** under the [MIT License](./LICENSE). Back up your worlds before use; authors are not liable for world corruption, crashes, or losses.
- **Third-Party API Costs & Privacy**: Using cloud LLM endpoints incurs provider billing and sends in-game chat/world summaries to your configured endpoint. Protect your API keys, avoid sending sensitive data in chat, and follow your provider's terms and local laws.
- **AI Output & Server Rules**: LLM-generated speech and actions do not reflect the authors' views. Only use on single-player worlds or servers where you have explicit permission; do not use it to break server rules.
- **AI Content Safety**: The mod does not filter AI-generated content; what the AI says depends on the model and persona you configure. Please supervise minors.
- See **[DISCLAIMER.md](./DISCLAIMER.md)** for the full legal notice, together with [TERMS_OF_USE.md](./TERMS_OF_USE.md), [PRIVACY.md](./PRIVACY.md), and [NOTICE.md](./NOTICE.md).

## Contact

For inquiries, feedback, or copyright/compliance notices, please contact: [dashuaishizhimao@qq.com](mailto:dashuaishizhimao@qq.com)
