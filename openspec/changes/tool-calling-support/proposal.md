## 背景

生成链路目前只能得到最终文本：`ChatGenerationStep` 直接 `chatClient.prompt()...call()`，
模型无法调用外部工具。若接入 Spring AI 的自动工具循环（黑盒），工具执行被封装在
`ChatModel` 内部，Flow 引擎的 `FlowExecutionListener` 只能看到一次 `chat-generation`
节点执行，**工具调用无法进入 Step 日志、错误路由与重试体系**——这与「Step 有自身日志」的既有约定冲突。

对应技术债：TD-005（Tool calling）、TD-006（MCP，依赖 TD-005）。

## 目标

- core 新增 `StepType.TOOL` 与 `AbstractToolStep`：一个类同时是 `ToolCallback`（供模型调用）
  与 `Step`（供 Flow 执行），实现「工具即 Step」的双视图。
- generation 新增支持工具的 `ToolChatGenerationStep`：保持与 `ChatGenerationStep` 相同的
  prompt/记忆/历史能力，关闭 ChatModel 内部工具循环，把模型返回的 `ChatResponse`、
  累积消息列表与待执行 `tool_calls` 写入上下文。
- Flow 通过 decider + 条件边 + LOOP 回边把「模型 → 工具 Step → 模型」串成显式循环，
  每个工具执行都是真实 FlowNode，天然获得 Step 日志 / 错误路由 / 重试。
- 默认同步、顺序执行（一轮多个 tool_calls 逐个执行）。

## 非目标

- 不实现工具级并行执行（一轮多工具并行为后续增强）
- 不实现 Human-in-the-Loop 审批（TD-007）
- 不实现 MCP 客户端接入（TD-006）
- 不改造 `chat_message` 表以持久化 tool 角色消息（TD-005 后续）
- 不改变既有 `ChatGenerationStep` / `StructuredChatGenerationStep` 行为

## 关键决策

| 决策 | 选择 | 原因 |
|------|------|------|
| 工具执行位置 | 方案甲：Flow 执行 `AbstractToolStep` 节点 | 保证工具调用进入 Step 日志 / 错误路由 / 重试 |
| StepType | 新增 `TOOL` | 语义清晰，便于监听器与可视化区分 |
| 双视图 | `AbstractToolStep implements ToolCallback` | 同一实现既能喂模型又能进图，避免重复实现 |
| 内部循环 | `internalToolExecutionEnabled(false)` | 拿回 tool_calls 控制权，交给 Flow 编排 |
| 多工具（一轮） | 顺序执行（decider 逐个派发） | v1 简单、可预期；并行为后续增强 |
| 调用入口 | 仍用 `ChatClient`（关闭内部循环） | 保留 advisor 链与 `ChatClientException` 包装 |

## 影响

- **aimi-rag-core**：`StepType` 新增 `TOOL`；新增 `AbstractToolStep`
- **aimi-rag-generation**：新增 `ToolChatGenerationStep`、`ToolGenerationResult`、`ToolCallingDecider`
- 其余模块无变更
