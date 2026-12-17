## ADDED Requirements

### Requirement: 工具步骤类型

The `StepType` enum SHALL include a `TOOL` value to identify steps that wrap an LLM tool.

#### Scenario: 工具步骤类型存在

- **WHEN** 读取 `StepType.TOOL`
- **THEN** 该枚举值存在，且可被 `Step.getType()` 返回

### Requirement: AbstractToolStep 双视图

The core module SHALL provide an abstract `AbstractToolStep` that is simultaneously a `Step<String,String>` and a
Spring AI `ToolCallback`, so the same implementation can be invoked by the model and executed by the Flow engine.

#### Scenario: 作为 ToolCallback 被调用

- **WHEN** 调用方或框架调用 `call(toolInput)` 或 `call(toolInput, toolContext)`
- **THEN** 委托到子类实现的 `executeTool(toolInput, toolContext)` 并返回其结果

#### Scenario: 作为 Step 被 Flow 执行

- **WHEN** `Flow.execute()` 执行该节点
- **THEN** `AbstractStep.process()` 调用 `doProcess`，后者以 `ToolContext.from(FlowContext.getAll())` 桥接上下文后
  委托 `call(...)`；结果写入配置的 output key（默认 `tool_result`）

#### Scenario: 元数据

- **WHEN** 读取 `getName()` / `getType()` / `getCategory()` / `getInputType()`
- **THEN** 分别为 `ToolDefinition.name()` / `StepType.TOOL` / `FlowCategory.QUERY`（可构造覆盖）/ `String.class`

#### Scenario: 默认输入解析

- **WHEN** 未显式提供 `InputResolver`
- **THEN** 从上下文以工具名为 key 读取 JSON 参数字符串，缺失时返回 `null`

#### Scenario: 异常包装

- **WHEN** `executeTool` 抛出异常
- **THEN** 由 `AbstractStep.process` 统一包装为 `StepExecuteException`，沿用既有重试与 ERROR 边错误路由
