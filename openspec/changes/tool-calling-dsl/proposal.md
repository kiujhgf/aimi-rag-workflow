## Why

工具调用目前需要手工装配：`step(ToolChatGenerationStep)` + `decider(ToolCallingDecider)` + 多个 `on(toolName).to(toolStep)` + LOOP 回边 + 工具注册，样板多、易错，且把「模型→工具→模型」循环的图结构细节暴露给每个调用方。同时 `AbstractToolStep` 落在 `aimi-rag-core`，让 core 引入了 Spring AI 的 tool 依赖（`ToolCallback`/`ToolDefinition`/`ToolContext`），破坏 core 的纯净性与模块边界。

## What Changes

- **aimi-rag-core**：`AbstractFlowBuilder` 暴露 protected 扩展钩子（自定义边、访问当前分支帧、注册结构节点），使子类能实现自定义结构语法糖；同时移除 `AbstractToolStep` 并移除 `spring-ai-model` 依赖（core 中仅 `AbstractToolStep` 使用它）。**BREAKING**：`AbstractToolStep` 从 `core.step` 包迁出。
- **aimi-rag-generation**：新增 `ToolFlowBuilder` 与 `ToolClientStage` / `ToolSelectorStage` 阶段接口，封装 `toolClient(chatClient).tools(tool...)` 语法糖（`tools()` 内部闭合分支），自动生成「LLM 节点 → 工具路由 decider → 工具节点 → 回 decider → 回 LLM」循环图。
- **aimi-rag-generation**：移入 `AbstractToolStep`（原 core 类），保持「工具即 Step」双视图。
- **aimi-rag-generation**：`ToolChatGenerationStep` 支持运行时动态注册工具（`addToolCallback`），供 `tools()` 在构建期把工具 Step 回填到生成节点。

## Capabilities

### New Capabilities

- `aimi-rag-core`: FlowBuilder 扩展钩子与 Tool 依赖解耦——`AbstractFlowBuilder` 开放子类扩展点，core 不再承载 Spring AI tool 类型。
- `aimi-rag-generation`: 工具调用 DSL——`toolClient().tools()` 语法糖、`AbstractToolStep` 移入、`ToolChatGenerationStep` 动态注册工具。

### Modified Capabilities

<!-- 当前 openspec/specs/ 尚无已同步主 spec，本次均为新增能力 -->

## Impact

- **aimi-rag-core**：`AbstractFlowBuilder`（新增 protected 钩子）；删除 `core/step/AbstractToolStep`；`pom.xml` 移除 `spring-ai-model`。
- **aimi-rag-generation**：新增 `ToolFlowBuilder`、`ToolClientStage`、`ToolSelectorStage`、`AbstractToolStep`；改造 `ToolChatGenerationStep`（可变工具列表）。
- 其余模块无变更。
