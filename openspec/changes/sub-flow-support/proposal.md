## 背景

`ToolChatGenerationStep` 需要配合 `ToolCallingDecider`、工具节点、LOOP 回边等多个节点才能正常工作，
对使用者学习成本高。理想形态是「配置一个 `.toolChat().tools(...)` 就完成全部编排」，类似
`loop()`/`parallel()` 的自动展开。

但 toolChat 的展开逻辑依赖 generation 的类，无法像 loop/parallel 一样硬编码进 core 的 `FlowBuilder`。
同时，core 目前不支持「一个 Flow 作为另一个 Flow 的节点」的子流程能力（对应 **TD-001**）。

## 目标

- core 新增 `SubFlowStep`：把 `Flow` 包装成 `Step`，支持嵌套，输入输出通过显式 key 映射，
  隔离 `FlowContext`，自动继承父 Flow 的监听器。
- generation 新增 `ToolExecutionStep`（一轮执行全部工具并逐条记录），并改造 `ToolCallingDecider`
  为循环判断，使 toolChat 循环能线性化地用现有 `loop()/endLoop()` 表达。
- generation 新增 `ToolChatFlow` 封装：一个调用构建「工具循环」子 Flow 并包装为 `SubFlowStep`。

## 非目标

- 不做并行子流程、子流程作为 skill/function call 的完整描述（TD-001 的 skill 部分留待后续）
- 不做子流程的 `FlowContext` 共享模式（本期固定为隔离 + 显式映射）
- 不做 MCP 接入（TD-006）
- 不改动 `ChatGenerationStep` / `StructuredChatGenerationStep` / `AbstractToolStep` 的既有行为

## 关键决策

| 决策 | 选择 | 原因 |
|------|------|------|
| 子流程表示 | `SubFlowStep extends AbstractStep<Void, Void>` | 复用 Step 执行模板（重试/错误路由/监听器） |
| FlowContext | 隔离 + `inputKeys`/`outputKeys` 显式映射 | 避免父子 key 冲突，映射清晰 |
| 监听器 | 自动继承父 Flow 监听器 | 子流程内部 step 事件冒泡到父监听器 |
| toolChat 循环 | 线性化：`loop(decider) + LLM + ToolExecutionStep` | 复用现有 `loop()/endLoop()`，core 不新增 LOOP 原语 |
| 工具执行 | 收敛到 `ToolExecutionStep` 一个节点，内部逐条记录 | 平衡简单性与可观测性 |
| 工具日志粒度 | 一个 ToolExecutionStep 节点 + 内部逐条 logger | 相比「每工具一节点」降低复杂度 |

## 影响

- **aimi-rag-core**：新增 `SubFlowStep`；`Flow.execute` 增加子流程监听器注入（一处 instanceof 检测）
- **aimi-rag-generation**：新增 `ToolExecutionStep`、`ToolChatFlow`；改造 `ToolCallingDecider`
- 其余模块无变更
