# 设计：FlowBuilder 改为 Stage 阶段视图 + CRTP（照参考实现）

## 1. 参考实现

`D:\workspace_ai\test-space\demo\src\main\java\com\example\demo\flow\builder\`

| 文件 | 职责 |
|------|------|
| `StartStage<S>` | `S start()` |
| `StepStage<P>` | `P next(Step)` / `BranchStage<P> decide(FlowDecider)` |
| `BranchStage<P>` | `OnStage<P> on(String)` / `BranchStage<P> next(Step)` / `P endBranch()` |
| `OnStage<P>` | `BranchStage<P> to(Step)` |
| `EndStage<S>` | `S end()` / `FlowExecutor build()` |
| `AbstractFlowBuilder<S>` | 唯一实现类，implements 全部 Stage |
| `BaseFlowBuilder` | `extends AbstractFlowBuilder<BaseFlowBuilder>` |

核心两点：

1. **Stage 接口 = 同一实例的静态视图**，用返回类型收窄「下一步合法动作」；
2. **状态 = `tails` 尾节点集合 + `scopes` 分支帧栈**，取代单游标与布尔标志。

## 2. 本项目的 Stage 接口（参考 + 补齐 loop/parallel）

demo 只有基础与分支；本项目需要补齐 loop / parallel / onFailure，并移除 `from`。

**命名已定**：按「方法名即所加节点类型」取词，`step` / `decider` / `loop` / `parallel` 各加一类节点，
与 `start` / `end` / `endBranch` / `endLoop` / `endParallel` 成对；不采用 demo 的位置化 `next` / `decide`
（`next` 隐藏了加的是什么节点，且本项目 `step` 与 `decider` 是不同节点类型，必须区分）。

```java
public interface StartStage<S> {
    S start();
}

public interface StepStage<P> {
    P step(Step<?, ?> step);
    BranchStage<P> decider(FlowDecider decider, String name);
    LoopStage<P> loop(FlowDecider decider);
    LoopStage<P> loop(FlowDecider decider, LoopConfig config);
    ParallelStage<P> parallel();
    ParallelStage<P> parallel(ExecutorService executor);
    ParallelStage<P> parallel(ExecutorService executor, ContextMerger merger);
    P onFailure(Step<?, ?> step);
    P onFailureToEnd();
}

public interface BranchStage<P> {
    OnStage<P> on(String status);
    BranchStage<P> step(Step<?, ?> step);
    BranchStage<P> decider(FlowDecider decider, String name);   // 嵌套
    LoopStage<P> loop(FlowDecider decider);                     // 嵌套
    LoopStage<P> loop(FlowDecider decider, LoopConfig config);
    ParallelStage<P> parallel();                                // 嵌套
    ParallelStage<P> parallel(ExecutorService executor, ContextMerger merger);
    BranchStage<P> onFailure(Step<?, ?> step);
    BranchStage<P> onFailureToEnd();
    P endBranch();
}

public interface OnStage<P> {
    BranchStage<P> to(Step<?, ?> step);
}

public interface LoopStage<P> {
    LoopStage<P> step(Step<?, ?> step);
    BranchStage<P> decider(FlowDecider decider, String name);   // 嵌套
    LoopStage<P> loop(FlowDecider decider);                     // 嵌套循环
    LoopStage<P> loop(FlowDecider decider, LoopConfig config);
    ParallelStage<P> parallel();                                // 嵌套
    ParallelStage<P> parallel(ExecutorService executor, ContextMerger merger);
    LoopStage<P> onFailure(Step<?, ?> step);
    LoopStage<P> onFailureToEnd();
    LoopStage<P> onFailureToLoopStart();
    LoopStage<P> onFailureToLoopStart(Step<?, ?> handler);
    P endLoop();
}

public interface ParallelStage<P> {
    ParallelStage<P> step(Step<?, ?> step);
    BranchStage<P> decider(FlowDecider decider, String name);   // 嵌套
    LoopStage<P> loop(FlowDecider decider);                     // 嵌套
    LoopStage<P> loop(FlowDecider decider, LoopConfig config);
    ParallelStage<P> parallel();                                // 嵌套并发
    ParallelStage<P> parallel(ExecutorService executor, ContextMerger merger);
    ParallelStage<P> onFailure(Step<?, ?> step);
    ParallelStage<P> onFailureToEnd();
    ParallelStage<P> on();                                      // 分支分隔
    P endParallel();
}

public interface EndStage<S> {
    S end();
    Flow build();
}
```

- `BranchStage.on(String)` 与 `ParallelStage.on()` 分属不同接口、参数不同，可共存。
- `LoopStage` / `ParallelStage` 补齐 `onFailure*`：现有实现里这两处都能挂错误边，不能因换 DSL 丢能力。
- `loop` / `parallel` 的配置重载直接留在 `StepStage`，保持现有调用写法（单一实现类，无需子 Builder）。
- `endBranch()` 显式退出条件块：分支尾留在 `tails`，后续 `step()` 从所有尾汇聚，`end()` 则全部连到 END。
- **允许任意嵌套**：三种结构阶段都暴露 `decider` / `loop` / `parallel` 入口；被收窄的只有
  「终端操作 `end()`/`build()`」和「其它结构的关闭方法」，见 §11。
- 关闭内层结构返回 `P`（全能力），因为单实现类无法表达「回到外层的哪一个 Stage」；
  外层阶段视图的恢复由运行时 `scopes` 栈校验兜底（§11.3）。

## 3. 单一实现 + CRTP

```java
public abstract class AbstractFlowBuilder<S extends AbstractFlowBuilder<S>>
        implements StartStage<S>, StepStage<S>, BranchStage<S>,
                   OnStage<S>, LoopStage<S>, ParallelStage<S>, EndStage<S> {

    protected final Graph<FlowNode, FlowEdge> graph = new DirectedPseudograph<>(FlowEdge.class);
    protected FlowNode startNode;
    protected FlowNode endNode;
    protected final Deque<Frame> frames = new ArrayDeque<>();   // 根帧 + 嵌套结构帧

    @SuppressWarnings("unchecked")
    protected S self() {
        return (S) this;
    }

    @Override public S start() { ...; frames.peek().tails.add(startNode); return self(); }

    @Override public S step(Step<?, ?> step) {
        ensureStarted();
        FlowNode node = addNode(new FlowNode(step));
        Frame frame = frames.peek();
        connectAll(frame.tails, node);        // 多尾隐式汇聚
        frame.tails.clear();
        frame.tails.add(node);
        return self();
    }
}
```

帧内统一是 `tails`（尾集合），因此嵌套后每层各自维护自己的尾，无需区分根层与子层。

与 demo 一致：`self()` 用 `(S) this` 强转；阶段方法 `return self()`。

## 4. 状态模型

| 现有 `FlowBuilder` | Stage 方案 |
|---|---|
| `currentNode` 单游标，`null` 三重语义 | 每帧一个 `tails` 尾集合，多尾隐式汇聚 |
| `inParallel` + `parallelBranchLastNodes` + `currentBranchFirstNode` + `newBranchStarted` | `frames` 帧栈：每帧 `tails` + `pendingEntryTails`（loop 延迟连首节点用） |
| 嵌套靠布尔互斥（且被显式禁止） | 栈天然嵌套，允许任意层 |
| 无编译期顺序约束 | 分支/循环/并发内部收窄（分支内无 `end`/`build`） |

帧类型：`RootFrame` / `BranchFrame(decider, closedBranchTails)` / `LoopFrame(entryTails, firstNode, decider)` /
`ParallelFrame(startNode, branchTails)`。所有帧统一暴露 `tails`，结构差异只在「进入时怎么连入口、退出时 `tails` 是什么」：

| 结构 | 进入 | 退出时的 `tails` |
|---|---|---|
| branch | 父 `tails` → decider 节点 | 所有分支尾（下一 `step()` 汇聚） |
| loop | 父 `tails` 延迟到循环体第一个 `step()` 才连 | `[loop decider]`（其后续边即循环出口） |
| parallel | 父 `tails` → `ParallelStart` | `[ParallelEnd]` |

## 5. 现有语义映射

| 现有操作 | Stage | 图操作 |
|---|---|---|
| `start()` / `end()` | Start / End | START/END 节点，`connectAll(tails, …)` |
| `step(x)` | Step / Branch / Loop / Parallel | 连当前尾 → 新节点 |
| `decider(d,name)` | Step | 尾 → decider；`decider(...)` 压入 `BranchScope` |
| `on(status).to(x)` | Branch → On | `decider -status-> x` |
| `endBranch()` | Branch | 退出条件块：分支尾留作 `tails`（取代 `from()` 收尾） |
| `onFailure(x)` / `onFailureToEnd()` | Step / Branch / Loop / Parallel | `ERROR` 边 |
| `loop(d)` … `endLoop()` | Step → Loop | 体尾 → decider，`decider -LOOP-> 首节点` |
| `parallel()` … `on()` … `endParallel()` | Step → Parallel | 各分支尾 → `ParallelEndStep` |
| `from(x)` / `from(d,name)` | — | **移除**（不再需要 `Map<Step, FlowNode>`） |

## 6. 扩展方式

新增能力 = 新增 Stage 接口 + 新子类，既有 Stage 不改：

```java
public interface RetryStage<P> {
    RetryStage<P> retry(int times);
    P endRetry();
}

public class RetryFlowBuilder extends AbstractFlowBuilder<RetryFlowBuilder>
        implements RetryStage<RetryFlowBuilder> { ... }
```

配置型能力（如 `toolClient().tools()`）仍建议留在 Step Builder，不进 DSL。

## 7. 代价与限制

| 项 | 说明 |
|---|---|
| 约束集中在子结构 | 因 `start()` / `step()` 返回 `S`/`P`（全能力），主线基本无约束；真正收窄的是 `BranchStage`/`LoopStage`/`ParallelStage` 内部 |
| 多层嵌套无静态约束 | 关闭内层结构只能返回 `P`（全能力），无法表达「回到外层的某个 Stage」；嵌套层数与关闭顺序靠运行时帧栈校验（§11.3） |
| `self()` 强转 | `(S) this`，泛型写错运行期才暴露 |
| `build()` 前置校验 | `end()` 返回 `S`（全能力），`start().build()` 仍能编译，需在 `build()` 内校验 `endNode != null` 且帧栈为空 |

## 8. 兼容策略

| 项 | 说明 |
|---|---|
| 方法名 | 全部保留 `step`/`decider`/`loop`/`endLoop`/`parallel`/`on`/`endParallel`/`onFailure*`，无重命名 |
| `build()` 位置 | 收进 `EndStage`（已定）；未调 `end()` 的调用补 `.end()` |
| 条件块收尾 | 新增 `endBranch()`；现有 `.decider(...).on(...).to(...).build()` 需补 `.endBranch()` |
| 空图写法 | `create().build()` → `create().start().end().build()`；`create()` 返回 `StartStage<FlowBuilder>` |
| 自动补齐 START/END | 移除：不再隐式建节点，缺 START/END 直接抛 `FlowValidationException` |
| `from()` | 移除；`Map<Step, FlowNode>` / `Map<String, FlowNode>` 一并删除 |
| 运行时行为 | 合法流程的图语义不变 |

## 9. 改动清单

| 文件 | 改动 |
|------|------|
| `flow/StartStage.java` / `StepStage.java` / `BranchStage.java` / `OnStage.java` / `LoopStage.java` / `ParallelStage.java` / `EndStage.java` | 新增 |
| `flow/AbstractFlowBuilder.java` | 重写为唯一实现类（`tails` + `scopes`） |
| `flow/FlowBuilder.java` | `extends AbstractFlowBuilder<FlowBuilder>`，`create()` 返回 `StartStage<FlowBuilder>` |
| `flow/Flow.java` | 递归 region 执行、并行区域按 `regionId` 配对、loop 计数按激活重置 |
| `flow/FlowValidator.java` | 按 `regionId` 递归校验，删除 `Nested parallel region detected` |
| `step/ParallelStartStep.java` / `step/ParallelEndStep.java` | 增加区域标识；内部池所有权（已关闭则重建，外部池不关闭） |
| `flow/FlowBuildState.java` / `FlowDsl.java` / `CoreDsl.java` / `LoopDsl.java` / `ParallelDsl.java` / `TransitionBuilder.java` | **移除**（trait 方案废弃） |
| 9 个测试类（约 50 个调用点） | 补 `.end()` / `.endBranch()`；删除 `from()` 用例；空图改写 |

## 10. 已确认决策

| # | 问题 | 结论 |
|---|---|---|
| 1 | 命名 | 按语义取词：保留 `step` / `decider`，不对齐 demo 的 `next` / `decide` |
| 2 | `build()` 位置 | 收进 `EndStage`，调用方补 `.end()` |
| 3 | `from()` | **移除**（单游标补丁；`tails` 天然汇聚，且 main 代码零调用） |
| 4 | loop / parallel | 用 Stage 表达（`LoopStage` / `ParallelStage`），不再走旧式运行时校验 |
| 5 | 嵌套 | 支持 loop / parallel / branch 任意层嵌套（非「保持禁止」），因此本次必须改造运行时引擎与校验器 |

## 11. 嵌套支持（任意层 loop / parallel / branch）

### 11.1 DSL 层

三种结构阶段都暴露 `decider` / `loop` / `parallel` 入口（§2），因此嵌套在语法上可写。
关闭内层结构返回 `P`，外层阶段视图无法静态恢复；**关闭方法必须与栈顶帧类型匹配**，否则运行时抛
`FlowValidationException`（`endLoop()` 只能关 `LoopFrame`，`endParallel()` 只能关 `ParallelFrame`，`endBranch()` 只能关 `BranchFrame`）。

### 11.2 构建期（帧栈）

- 进入结构：父帧 `tails` 连到结构入口，父帧 `tails` 清空，压入子帧（loop 的入口延迟到第一个 `step()`）
- 退出结构：子帧结算出 `exitTails`，作为父帧 `tails`，弹栈（映射见 §4 表）
- `build()` 时帧栈必须为空，否则「结构未闭合」

### 11.3 现有运行时引擎不支持嵌套（必须改）

已核实的阻塞点：

| 位置 | 现状 | 影响 |
|---|---|---|
| `Flow.executeParallel` + `Flow.findParallelEnd` | 从 start 线性/广度搜索「第一个 ParallelEnd」 | 嵌套时内层 End 被当成外层 End，配对错位 |
| `Flow.executeBranch` | 不识别 `ParallelStartStep`，把它当普通 Step 执行后沿单条边线性走 | 分支内嵌套并行不会并行执行，且丢失其余分支 |
| `Flow.executeBranch` | 没有 loop 迭代计数 | 并行分支内的 loop 无 `maxIterations` 保护，可能死循环 |
| `Flow.execute` 的 `loopCounters` | 以 decider 名为 key，跨外层迭代累加 | 内层 loop 会被外层历史累计提前判定超限，需按激活重置 |
| `ParallelStartStep` | 内部池在退出时 `shutdown()`，`executorService` 字段仍非空 | 同一 step 实例在循环/嵌套中被再次执行时复用已关闭池 |

改造方向：

1. **并行区域配对由构建期记录**：`parallel()`/`endParallel()` 给 `ParallelStartStep` 与 `ParallelEndStep` 打同一个 `regionId`（或互相持有引用），运行期与校验期都不再靠图搜索猜配对。
2. **执行改为递归 region 模型**：把 `executeBranch` 与主循环统一为同一个 `runRegion(start, context, stopAt)`，遇 `ParallelStart` 递归调用 `executeParallel(parentContext)`，子分支的合并结果写入**分支自己的 context**，再由外层 `ParallelEndStep` 合并。
3. **loop 计数按激活重置**：`LOOP` 边构建 `首节点 → decider` 映射；每次执行到循环首节点时清零该 loop 计数；区域执行（含并行分支）共用同一套计数保护。
4. **执行器所有权**：只有内部创建的池才在退出时关闭；共享/外部池不关；已关闭的内部池在再次进入时重建。

### 11.4 校验器（FlowValidator）

- 删除 `Nested parallel region detected` 拒绝逻辑；
- 区域校验改为按 `regionId` 递归：每层单独校验「分支非空、分支互斥、出口唯一、不得跨层连边」；
- `LOOP` 边仍排除在环检测外，嵌套循环无需额外图校验；保留「循环体至少一个 step」的构建期校验。

### 11.5 影响

- `proposal.md` 原「非目标：不改变 `Flow.execute()` 执行逻辑」作废，改为本次一并改造；
- 涉及 `Flow`、`FlowValidator`、`ParallelStartStep` / `ParallelEndStep`，回归面大于纯 DSL 重构；
- 现有 `shouldThrowWhenNestedLoop` / `shouldThrowWhenNestedParallel` 反转为正向用例。
