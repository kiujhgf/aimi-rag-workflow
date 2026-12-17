## ADDED Requirements

### Requirement: 子流程步骤

The core module SHALL provide `SubFlowStep` that wraps a `Flow` as a `Step`, allowing a flow to be nested inside another flow.

#### Scenario: 作为 Step 执行子流程

- **WHEN** 父 `Flow.execute` 执行到 `SubFlowStep` 节点
- **THEN** 内部调用子 `Flow.execute`，子流程的节点按顺序执行

#### Scenario: 隔离 FlowContext

- **WHEN** `SubFlowStep` 执行
- **THEN** 子流程使用独立 `FlowContext`，不与父 context 共享键空间，且生成独立的 `EXECUTION_ID`

#### Scenario: 输入映射

- **WHEN** builder 配置 `inputKeys` 含 `conversation_id`、`question`
- **THEN** 执行前从父 context 把这两个 key 的非 null 值复制到子 context

#### Scenario: 输出映射

- **WHEN** builder 配置 `outputKeys` 含 `answer`
- **THEN** 子流程执行后，把子 context 的 `answer` 复制回父 context

### Requirement: 子流程监听器继承

The sub-flow SHALL automatically inherit the parent flow's `FlowExecutionListener` instances.

#### Scenario: 内部事件冒泡

- **WHEN** 子流程内部 step 执行
- **THEN** 其 `onStepStart` / `onStepSuccess` / `onStepFailure` 冒泡到父 Flow 的监听器

#### Scenario: 去重

- **WHEN** `SubFlowStep` 在同一循环中多次执行
- **THEN** 监听器不重复累积（继承时按引用去重）

### Requirement: 子流程元数据

`SubFlowStep` SHALL expose a configurable name, type `CUSTOM`, and a configurable category defaulting to `QUERY`.

#### Scenario: 元数据

- **WHEN** 读取 `getName()` / `getType()` / `getCategory()`
- **THEN** 分别为 builder 传入的 name / `StepType.CUSTOM` / 配置的 category（默认 `QUERY`）
