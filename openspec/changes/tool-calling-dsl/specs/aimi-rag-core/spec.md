## ADDED Requirements

### Requirement: FlowBuilder 子类扩展点

The `AbstractFlowBuilder` SHALL expose `protected` extension points that allow subclasses to assemble custom
structures (e.g. the tool-calling loop) without modifying the public DSL or the builder's internal state contract.

#### Scenario: 子类可添加带状态的边

- **WHEN** 子类需要连接两个已存在的节点并指定边状态（如 `LOOP` 回边、工具结果回边、`end` 条件边）
- **THEN** 它可以通过一个 `protected` 方法添加该边，而无需访问底层 `graph` 字段

#### Scenario: 子类可获取最近加入的节点

- **WHEN** 子类调用 `step(...)` 或 `decider(...)` 后需要拿到刚加入的节点引用
- **THEN** 它可以通过一个 `protected` 访问器获取该节点，用于后续添加自定义边

#### Scenario: 子类可获取当前分支的决策器节点

- **WHEN** 子类处于一个分支结构内（`decider(...)` 之后）
- **THEN** 它可以通过一个 `protected` 访问器获取当前分支帧的 decider 节点

#### Scenario: 子类可获取或创建 END 节点

- **WHEN** 子类需要把一条边连接到流程结束节点
- **THEN** 它可以通过一个 `protected` 访问器获取（必要时创建）END 节点

### Requirement: core 与 Spring AI tool 类型解耦

The `aimi-rag-core` module SHALL NOT depend on Spring AI tool types (`ToolCallback`, `ToolDefinition`,
`ToolContext`); tool-related code SHALL live in the generation module.

#### Scenario: AbstractToolStep 移出 core

- **WHEN** 检查 `aimi-rag-core` 源码
- **THEN** 不存在 `AbstractToolStep`，也不存在任何 `org.springframework.ai.tool.*` 或
  `org.springframework.ai.chat.model.ToolContext` 的 import

#### Scenario: core 移除 spring-ai-model 依赖

- **WHEN** 构建 `aimi-rag-core`
- **THEN** 其 `pom.xml` 不再声明 `spring-ai-model` 依赖（该依赖仅由已移出的 `AbstractToolStep` 使用）
