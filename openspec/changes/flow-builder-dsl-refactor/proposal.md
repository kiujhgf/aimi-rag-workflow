## 背景

现有 [FlowBuilder](../../../aimi-rag-core/src/main/java/io/github/aimi/rag/workflow/core/flow/FlowBuilder.java)
是 450+ 行的「上帝类」：

1. **无阶段约束**——分支里能 `end()`，非法顺序只靠运行期 `if` + 布尔标志；
2. **无扩展点**——新增结构只能改这个类；
3. **游标语义重载**——单个 `currentNode` 用 `null` 同时表示「未开始 / 并发刚开 / 分支待连」。

参考实现：`D:\workspace_ai\test-space\demo\src\main\java\com\example\demo\flow\builder\*Stage`。

## 目标

**照参考实现的 Stage 模式重构**：

- **Stage 阶段接口**（`StartStage` / `StepStage` / `BranchStage` / `OnStage` / `EndStage`），
  用返回类型表达「下一个合法动作」，子结构内部收窄（分支内无 `end()`/`build()`）
- **单一实现 + CRTP**：`AbstractFlowBuilder<S extends AbstractFlowBuilder<S>>` 实现全部 Stage，
  Stage 只是同一实例的静态视图，`self()` 返回 `S`
- **状态模型**：每帧 `tails`（尾集合）+ `frames` 帧栈替代
  `currentNode` + `inParallel` + `parallelBranchLastNodes` + `newBranchStarted`
- **补齐本项目能力**：在参考实现基础上增加 `LoopStage` / `ParallelStage` / `onFailure*` / `endBranch`，
  并**移除** `from()`（单游标模型的补丁，`tails` 下无意义）
- **支持任意层嵌套**：loop / parallel / branch 互相嵌套；为此同步改造 `Flow` 执行引擎与 `FlowValidator`
  （区域配对、递归执行、loop 计数按激活重置、放开嵌套并行校验）

## 非目标

- **不做接口拆分 trait**（不引入 `CoreDsl`/`LoopDsl`/`ParallelDsl` + `FlowBuildState`，该方案已废弃）
- **不做强约束改进**（不把 `start()`/`step()` 收窄为 `StepStage`，主线保持全能力）
- **不解决子流程**（TD-001）
- 不改变 `FlowEdge` 的 `WILDCARD`/`ERROR`/`LOOP` 语义；`Flow.execute()` 的改动仅限支持嵌套，正常路径语义不变

## 关键决策

| 决策 | 选择 | 原因 |
|------|------|------|
| 接口语义 | Stage 阶段视图（参考实现） | 用返回类型引导合法顺序，分支/循环/并发内部收窄 |
| 实现结构 | 单一 `AbstractFlowBuilder<S>` implements 全部 Stage | Stage 只是同一实例的不同视图 |
| 自类型 | CRTP `S extends AbstractFlowBuilder<S>`，`self()` 强转 | 与参考实现一致 |
| 状态模型 | `tails` 列表 + `scopes` 帧栈 | 多尾表达汇聚；栈表达嵌套；消除 `null` 多重语义 |
| trait 方案 | **废弃** | 按参考实现回到 Stage 模式 |
| 命名 | 保留 `step` / `decider` | 方法名即所加节点类型，`step`/`decider`/`loop`/`parallel` 自成一系；demo 的 `next`/`decide` 位置化且丢失节点类型信息 |
| `build()` 位置 | 收进 `EndStage` | 构建必须显式以 `end()` 收尾 |
| `from()` | **移除** | 单游标补丁；`tails` 天然汇聚，main 代码零调用 |
| loop / parallel | Stage 表达 | `LoopStage` / `ParallelStage`，与分支同套静态收窄 |
| 嵌套 | 支持任意层 | 三种结构阶段互相暴露入口；关闭内层返回 `P`，层数与关闭顺序靠帧栈运行时校验 |
| 运行时 | `Flow` 递归 region 执行 + 区域配对下移构建期 | 现有 `findParallelEnd` / `executeBranch` / `loopCounters` 均不支持嵌套 |

## 影响

- **aimi-rag-core**：新增 7 个 Stage 接口；`AbstractFlowBuilder` 重写为唯一实现类；
  `FlowBuilder` 改为具体子类；**移除** `FlowBuildState`/`FlowDsl`/`CoreDsl`/`LoopDsl`/`ParallelDsl`/`TransitionBuilder`
- **运行时**：`Flow`（递归 region 执行、loop 计数重置）、`FlowValidator`（按 `regionId` 递归校验、移除嵌套并行拒绝）、
  `ParallelStartStep`/`ParallelEndStep`（区域标识与执行器所有权）
- **调用方**：方法名不变；需补 `.end()`、条件块补 `.endBranch()`、空图改 `create().start().end().build()`
- 现有 `stepNodeMap`/`deciderNodeMap`/`from` 删除；不再隐式补 START/END
- **行为变化**：嵌套 loop / parallel 由「构建期直接拒绝」变为「支持」，原两条负向测试反转为正向
