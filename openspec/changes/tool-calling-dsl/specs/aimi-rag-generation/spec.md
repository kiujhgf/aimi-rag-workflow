## ADDED Requirements

### Requirement: toolClient().tools() 工具调用 DSL

The generation module SHALL provide a flow builder (`ToolFlowBuilder`) with a `toolClient(...)` entry that wires a
tool-calling loop as a single fluent expression: `toolClient(chatClient).tools(tool...)`.

#### Scenario: toolClient 加入生成节点与路由决策器

- **WHEN** 调用 `toolClient(chatClient)` 且当前处于可追加步骤的位置
- **THEN** 一个 `ToolChatGenerationStep` 被作为 step 加入图中
- **AND** 一个 `ToolCallingDecider` 被作为 decider 加入图中，并进入分支阶段
- **AND** 返回一个选择器阶段（`ToolSelectorStage`），其唯一后续动作是 `tools(...)`

#### Scenario: tools 加入工具并闭合循环

- **WHEN** 在 `toolClient(...)` 之后调用 `tools(toolA, toolB)`
- **THEN** 每个工具 Step 作为 `ToolCallingDecider` 的一条条件边加入图中（边状态 = 工具名）
- **AND** 每个工具 Step 被注册到该 `ToolChatGenerationStep` 的 toolCallbacks，供模型调用
- **AND** 每个工具 Step 的出边回到 `ToolCallingDecider`
- **AND** 从 `ToolCallingDecider` 到 `ToolChatGenerationStep` 的回边被加入（回到模型下一轮）
- **AND** 从 `ToolCallingDecider` 到 END 的结束边被加入
- **AND** 分支阶段闭合（内部调用 `super.endBranch()`），返回父阶段继续链式

#### Scenario: 单工具调用

- **WHEN** 只用 `tools(singleTool)` 声明一个工具
- **THEN** 图中只加入该工具的一条条件边与该工具节点，循环结构仍然成立

### Requirement: 生成节点动态注册工具

The `ToolChatGenerationStep` SHALL support registering tool callbacks after construction, so the DSL can attach
tool steps to the generation node as they are declared.

#### Scenario: 运行时添加工具回调

- **WHEN** 对已构建的 `ToolChatGenerationStep` 调用 `addToolCallback(tool)` 或 `addToolCallbacks(tools)`
- **THEN** 后续模型调用携带新增的工具定义
- **AND** 通过 `getToolCallbacks()` 可观察到全部已注册工具

#### Scenario: 初始工具列表仍可用

- **WHEN** 通过 builder 的 `toolCallbacks(...)` 传入初始工具，并在之后继续 `addToolCallback(...)`
- **THEN** 两次注册的工具共同参与后续模型调用

### Requirement: 工具循环上限保护

The tool-calling loop SHALL be guarded by a loop iteration limit, so an agent that keeps requesting tools cannot
loop forever.

#### Scenario: 超出上限

- **WHEN** 工具循环的迭代次数超过配置的 `LoopConfig.maxIterations`（默认 20）
- **THEN** `Flow.execute()` 抛出 `FlowException`，流程失败

### Requirement: Tool 基础设施落在 generation

The generation module SHALL host the tool-as-step base class previously located in core.

#### Scenario: AbstractToolStep 位于 generation

- **WHEN** 检查 `aimi-rag-generation` 源码
- **THEN** 存在 `AbstractToolStep`（实现 `ToolCallback` 与 `Step` 双视图）
- **AND** 其行为与原 core 实现一致（`getName()` 为工具名、`getType()` 为 `TOOL`、`executeTool` 汇聚两条调用链）
