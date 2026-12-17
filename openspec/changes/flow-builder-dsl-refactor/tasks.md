# 开发计划：FlowBuilder 改为 Stage 阶段视图 + CRTP（照参考实现）

> **状态：待评审，尚未开发。** 所有任务均为 `[ ]`。
> 参考实现：`D:\workspace_ai\test-space\demo\src\main\java\com\example\demo\flow\builder\*Stage`
> 注意：当前工作区仍是已废弃的 trait 实现，实施时需先移除。

## 概述

按参考实现把 `FlowBuilder` 改为「Stage 阶段接口 + 单一实现类 + CRTP + 帧栈 `tails`」，
补齐 loop / parallel / onFailure / endBranch，移除 `from`，并支持任意层嵌套
（含 `Flow` 执行引擎与 `FlowValidator` 改造）。

**模块**：aimi-rag-core（`flow` 包 + 回归测试）

---

## 阶段一：Stage 接口

- [ ] Task 1.1: 基础阶段
  - `flow/StartStage.java`：`S start()`
  - `flow/StepStage.java`：`step` / `decider` / `loop`（含 `LoopConfig` 重载）/ `parallel`（含 `ExecutorService`、`ContextMerger` 重载）/ `onFailure` / `onFailureToEnd`
  - `flow/EndStage.java`：`end()` / `build()`（**唯一** `build()` 出口）

- [ ] Task 1.2: 分支阶段
  - `flow/BranchStage.java`：`on(String)` / `step` / `decider` / `loop`（含 `LoopConfig`）/ `parallel`（含 `ExecutorService`、`ContextMerger`）/ `onFailure` / `onFailureToEnd` / `endBranch() → P`
  - `flow/OnStage.java`：`to(Step) → BranchStage<P>`

- [ ] Task 1.3: 循环 / 并发阶段
  - `flow/LoopStage.java`：`step` / `decider` / `loop`（嵌套）/ `parallel`（嵌套）/ `onFailure` / `onFailureToEnd` / `onFailureToLoopStart`（含 handler 重载）/ `endLoop() → P`
  - `flow/ParallelStage.java`：`step` / `decider` / `loop`（嵌套）/ `parallel`（嵌套并发）/ `onFailure` / `onFailureToEnd` / `on()` / `endParallel() → P`
  - 三种结构阶段均不暴露 `end()` / `build()` 与其它结构的关闭方法

---

## 阶段二：实现类

- [ ] Task 2.1: 状态模型
  - `flow/AbstractFlowBuilder.java`（重写）
  - `graph` / `startNode` / `endNode`
  - `Deque<Frame> frames`：`RootFrame` / `BranchFrame(decider, closedBranchTails)` / `LoopFrame(entryTails, firstNode, decider)` / `ParallelFrame(startNode, branchTails)`，每帧持有 `tails` + `pendingEntryTails`
  - 进入/退出结构时的 `tails` 转移（§4 表）；`connectAll(tails, node)` 隐式汇聚；`self()` 返回 `S`

- [ ] Task 2.2: 各阶段实现
  - `start` / `step` / `decider` / `end`
  - `on` / `to` / `endBranch`
  - `loop` / `endLoop` / `onFailureToLoopStart`
  - `parallel` / `on()` / `endParallel`
  - `onFailure` / `onFailureToEnd`
  - `build()` 校验 `endNode != null` 且 `frames` 为空，缺失/未闭合抛 `FlowValidationException`（去掉自动补 START/END）
  - 关闭方法校验栈顶帧类型（`endBranch`/`endLoop`/`endParallel` 错配即抛异常）

- [ ] Task 2.3: 清理 trait 方案
  - **删除** `FlowBuildState.java`、`FlowDsl.java`、`CoreDsl.java`、`LoopDsl.java`、
    `ParallelDsl.java`、`TransitionBuilder.java`（由 `OnStage` 取代）
  - 删除 `stepNodeMap` / `deciderNodeMap` / `from(...)` 及其索引维护代码

- [ ] Task 2.4: 入口
  - `flow/FlowBuilder.java`：`extends AbstractFlowBuilder<FlowBuilder>`，`create()` 返回 `StartStage<FlowBuilder>`

---

## 阶段三：迁移与验证

- [ ] Task 3.1: 调用方迁移
  - 方法名不变（`step` / `decider` / `loop` / `endLoop` / `parallel` / `on` / `endParallel` / `onFailure*`）
  - 补 `.end()`：原 `.start().step(x).build()` → `.start().step(x).end().build()`
  - 补 `.endBranch()`：原 `.decider(d,n).on("A").to(a).build()` → `...endBranch().end().build()`
  - 空图：`FlowBuilder.create().build()` → `create().start().end().build()`
  - 删除 `from()` 用例（`FlowBuilderTest#shouldSupportFromStep`、`FlowExecutionTest`
    及 `FlowBuilderTest` 中 `from(defaultStep)` 收尾写法，改用 tails 自然收尾）

- [ ] Task 3.2: 等价性
  - 复用 `FlowBuilderTest` / `FlowExecutionTest` / `FlowErrorRoutingTest` / `LoopErrorContinueTest`
  - 断言新旧图（节点 / 边 / status）一致；`mvn -pl aimi-rag-core test` 全绿

- [ ] Task 3.3: 编译期约束
  - 负向用例（文档记录）：分支内 `end()`/`build()` 编译失败、`on()` 后必须 `to()`

- [ ] Task 3.4: 扩展性
  - 新增测试用 Stage 接口 + 子类，断言既有 Stage 无需改动、链式类型正确

---

## 阶段四：运行时与校验（嵌套支持）

- [ ] Task 4.1: 并行区域配对
  - `ParallelStartStep` / `ParallelEndStep` 增加 `regionId`（或 start↔end 互相引用），由 `parallel()` / `endParallel()` 赋值
  - `Flow` 与 `FlowValidator` 统一按 `regionId` 配对，删除 `findParallelEnd` / `findParallelEndFromStart` 的线性搜索

- [ ] Task 4.2: 递归 region 执行
  - `Flow` 抽出 `runRegion(start, context, stopAt)`，主循环与 `executeBranch` 共用
  - 遇 `ParallelStart` 递归 `executeParallel`，内层合并写入分支自己的 subContext，再由外层 `ParallelEndStep` 合并

- [ ] Task 4.3: loop 计数按激活重置
  - 由 `LOOP` 边构建 `首节点 → decider` 映射；执行到首节点时清零该 loop 计数
  - region 执行（含并行分支）统一带 `maxIterations` 保护

- [ ] Task 4.4: 执行器所有权
  - 仅内部创建的池在退出时 `shutdown`；已关闭的内部池再次进入时重建；外部/共享池不关闭

- [ ] Task 4.5: 校验器
  - 删除 `Nested parallel region detected`
  - 按 `regionId` 递归校验：分支非空、分支互斥、出口唯一、不得跨层连边
  - 保留「循环体至少一个 step」校验

---

## 阶段五：嵌套回归

- [ ] Task 5.1: 嵌套循环（两层；内层每轮重置，内外计数互不影响）
- [ ] Task 5.2: loop 内 parallel、parallel 分支内 loop
- [ ] Task 5.3: 嵌套 parallel（两层、三层），校验上下文合并结果
- [ ] Task 5.4: 三层混合（loop → parallel → loop）
- [ ] Task 5.5: 反向用例
  - 结构未闭合 → `build()` 抛 `FlowValidationException`
  - 关闭方法错配（如 `endLoop()` 关并发）→ 抛 `FlowValidationException`
  - `shouldThrowWhenNestedLoop` / `shouldThrowWhenNestedParallel` 反转为正向用例
- [ ] Task 5.6: 全量回归 `mvn -pl aimi-rag-core test`
