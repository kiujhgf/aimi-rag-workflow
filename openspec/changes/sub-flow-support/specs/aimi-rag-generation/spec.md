## MODIFIED Requirements

### Requirement: 工具循环判定

`ToolCallingDecider` SHALL act as a loop guard rather than a per-tool dispatcher.

#### Scenario: 有答案则结束

- **WHEN** 上下文 `answer` 非空
- **THEN** `decide` 返回 `end`

#### Scenario: 无答案则继续循环

- **WHEN** 上下文 `answer` 为空
- **THEN** `decide` 返回 `LOOP`

## ADDED Requirements

### Requirement: 工具执行步骤

The generation module SHALL provide `ToolExecutionStep` that executes all pending tool calls in a single round.

#### Scenario: 一轮执行多个工具

- **WHEN** 上下文 `tool_calls` 含多个调用
- **THEN** 顺序执行全部工具，聚合为单条 `ToolResponseMessage` 追加到累积消息，并清空 `tool_calls`

#### Scenario: 空 tool_calls 跳过

- **WHEN** 上下文 `tool_calls` 为空
- **THEN** 不执行任何工具，直接返回

#### Scenario: 逐条记录

- **WHEN** 每个工具执行
- **THEN** 记录一条包含工具名/参数的日志

### Requirement: toolChat 子流程封装

The generation module SHALL provide `ToolChatFlow` that builds a tool-loop sub-flow and wraps it as a `SubFlowStep`.

#### Scenario: 一个节点完成编排

- **WHEN** 调用 `ToolChatFlow.asStep(chatClient, tools, options)`
- **THEN** 返回一个 `SubFlowStep`，内部为 `loop(ToolCallingDecider) + ToolChatGenerationStep + ToolExecutionStep`，
  输入映射 `conversation_id`/`question`，输出映射 `answer`

#### Scenario: 循环上限

- **WHEN** 工具循环轮数超过配置的 `maxIterations`
- **THEN** 抛出 `FlowException`

### Requirement: 失败行为

Tool-loop failures SHALL surface through the existing error mechanism.

#### Scenario: 工具执行异常

- **WHEN** `ToolExecutionStep` 执行工具抛异常
- **THEN** 由 `AbstractStep` 包装为 `StepExecuteException`，走既有重试/错误路由
