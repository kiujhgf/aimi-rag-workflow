## ADDED Requirements

### Requirement: 支持工具调用的生成步骤

The generation module SHALL provide `ToolChatGenerationStep` that keeps the prompt/memory/history capabilities of
`ChatGenerationStep` and additionally supports tools, while disabling the ChatModel internal tool-execution loop.

#### Scenario: 关闭内部循环

- **WHEN** 执行 `ToolChatGenerationStep`
- **THEN** 请求携带 `internalToolExecutionEnabled(false)` 与已注册的工具定义，模型返回原始 `ChatResponse`
  （可能含 tool_calls），由 Flow 而非 ChatModel 执行工具

#### Scenario: 模型要求调用工具

- **WHEN** 模型响应包含 tool_calls
- **THEN** 步骤把累积消息写入 `messages`、待执行调用写入 `tool_calls`，且不写 `answer`

#### Scenario: 模型给出最终文本

- **WHEN** 模型响应不含 tool_calls
- **THEN** 步骤把最终文本写入 `answer`，并清空 `tool_calls`

#### Scenario: 返回载体

- **WHEN** `doProcess` 返回
- **THEN** 返回值为 `ToolGenerationResult`，包含 `ChatResponse`、`messages`、待执行 `tool_calls` 与 `answer`

### Requirement: 工具循环编排

The Flow SHALL be wired with a decider (`ToolCallingDecider`) that routes between the LLM step and tool steps,
forming an explicit loop guarded by `LoopConfig.maxIterations`.

#### Scenario: 派发工具

- **WHEN** 上下文 `tool_calls` 非空
- **THEN** decider 弹出首个调用、写入 `tool_args` 与当前调用标识，返回对应工具名，条件边路由到该工具的
  `AbstractToolStep` 节点

#### Scenario: 执行结果回灌

- **WHEN** 一个 `AbstractToolStep` 执行完成并写入 `tool_result`
- **THEN** decider 把该结果作为 `ToolResponseMessage` 追加到 `messages`，随后继续派发或回到 LLM

#### Scenario: 回到模型进行下一轮

- **WHEN** `tool_calls` 为空且尚未产生 `answer`
- **THEN** decider 返回 `LOOP`，路由回 `ToolChatGenerationStep`

#### Scenario: 结束

- **WHEN** `tool_calls` 为空且 `answer` 已存在
- **THEN** decider 返回 `end`，流程结束

### Requirement: 同步顺序执行

Multiple tool calls returned in a single model round SHALL be executed sequentially, one tool step at a time.

#### Scenario: 一轮多个工具调用

- **WHEN** 模型一轮返回 A、B 两个 tool_calls
- **THEN** decider 先派发 A，A 完成后回到 decider 再派发 B，B 完成后回到 LLM；两者不并行

### Requirement: 循环上限

The tool loop SHALL be protected by `LoopConfig.maxIterations`.

#### Scenario: 超限

- **WHEN** 循环迭代超过 `maxIterations`
- **THEN** `Flow` 抛出 `FlowException`，流程失败

### Requirement: 错误处理

A tool execution failure SHALL surface as a step-level error through the existing mechanism.

#### Scenario: 工具抛异常

- **WHEN** `executeTool` 抛出异常且重试耗尽
- **THEN** 该节点返回失败并触发 `ERROR` 边（若配置）或流程失败；监听器收到 `onStepFailure`

#### Scenario: 模型调用异常

- **WHEN** 模型调用抛出异常
- **THEN** 由 `AbstractStep` 既有重试/失败路由机制处理，`ChatClient` 的 advisor 链与异常包装保留

### Requirement: 已知限制

Tool-call messages SHALL NOT be persisted to chat history in this change; this remains TD-005 scope.

#### Scenario: 历史记录

- **WHEN** 流程完成
- **THEN** 聊天历史仅记录最终 assistant 文本，不包含中间 tool 消息
