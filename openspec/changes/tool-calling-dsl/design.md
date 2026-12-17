## Context

工具调用的基础设施已在 `tool-calling-support` 中落地：`AbstractToolStep`（core，工具即 Step 双视图）、
`ToolChatGenerationStep` / `ToolCallingDecider` / `ToolGenerationResult`（generation）。但装配「模型 → 工具 → 模型」
循环仍需手工拼 `step + decider + 多个 on/to + LOOP 回边 + 工具注册`，样板多且把图结构细节暴露给调用方。

同时 `AbstractToolStep` 落在 `aimi-rag-core`，使 core 依赖 Spring AI 的 tool 类型（`ToolCallback` /
`ToolDefinition` / `ToolContext`）与 `spring-ai-model`，破坏 core 的纯净性。

约束：`aimi-rag-core` 不能依赖 `aimi-rag-generation`（依赖方向是 generation → core），因此
`toolClient()` 语法糖必须落在 generation，通过 `AbstractFlowBuilder` 的子类扩展点实现。

## Goals / Non-Goals

**Goals:**
- 提供 `toolClient(chatClient).tools(tool...)` 一句话封装工具循环
- 把 `AbstractToolStep` 从 core 移到 generation，并移除 core 的 `spring-ai-model` 依赖
- 让 `ToolChatGenerationStep` 支持构建期动态注册工具

**Non-Goals:**
- 不实现工具级并行执行（一轮多工具仍顺序执行）
- 不实现 MCP 客户端、Human-in-the-Loop
- 不持久化 tool 角色消息（TD-005）
- 不改变 `ChatGenerationStep` / `StructuredChatGenerationStep`

## Decisions

### 1. DSL 形态：新子类 + 新阶段接口（generation）

沿用 FlowBuilder 的「Stage 接口 + CRTP + 单一实现类」扩展方式，在 generation 新增：

```java
public interface ToolClientStage<P> {
    ToolSelectorStage<P> toolClient(ChatClient chatClient);
}

public interface ToolSelectorStage<P> {
    ToolSelectorStage<P> tool(AbstractToolStep tool);
    P tools(AbstractToolStep... tools);
    P tools(List<AbstractToolStep> tools);
}

public class ToolFlowBuilder extends AbstractFlowBuilder<ToolFlowBuilder>
        implements ToolClientStage<ToolFlowBuilder>, ToolSelectorStage<ToolFlowBuilder> {
    public static StartStage<ToolFlowBuilder> create() { return new ToolFlowBuilder(); }
}
```

用法：

```java
Flow flow = ToolFlowBuilder.create()
        .start()
        .toolClient(chatClient)
        .tools(weatherTool, timeTool)
        .end()
        .build();
```

选择 `ToolFlowBuilder` 独立子类而非改 `FlowBuilder`：`FlowBuilder` 在 core，无法引用 generation 的
`ToolChatGenerationStep` / `AbstractToolStep`。

### 2. AbstractFlowBuilder 暴露 protected 扩展点（core）

把语法糖需要但当前为 private 的能力提升为 `protected`（不改公开 DSL）：

| 钩子 | 用途 |
|------|------|
| `protected FlowNode lastNode()` | 取最近加入的节点（genStep / 工具 / decider 的引用） |
| `protected FlowNode currentBranchDecider()` | 取当前分支帧的 decider 节点（工具回边目标） |
| `protected void link(FlowNode from, FlowNode to, FlowEdge edge)` | 加带状态的边（工具回边、LOOP 回边、end 边） |
| `protected FlowNode endNode()` | 取/创建 END 节点（end 边目标） |
| `protected FlowNode addStepNode(Step)` | 只注册一个 step 节点（不接线、不改帧 tails），供 `link` 自行接线 |

`link` 即现有 private `connect(FlowNode, FlowNode, FlowEdge)` 的 protected 版本；`lastNode` 即现有
`lastNode` 字段的访问器。不新增状态模型，不改变现有 Stage 行为。

> 补充：为满足 Flow 的「非法环检测」与运行时路由，还需让 `Flow.findNextNode` 在无 wildcard 出边时沿
> 步骤节点的 `LOOP` 出边继续（工具节点仅以 `LOOP` 回边返回 decider），详见第 4 节。

### 3. 工具循环图结构

`toolClient` / `tools` 内部复用现有 `step` / `decider` / `on` / `to` / `endBranch`，并用
`link` 补回边：

```
start → ToolChatGenerationStep → ToolCallingDecider ─┬─(工具名A)─► ToolStep A ─┐
                                                      ├─(工具名B)─► ToolStep B ─┤
                                                      ├─("LOOP")────────────────┴─► 回 ToolChatGenerationStep
                                                      └─("end")─► END
```

- `toolClient(chatClient)`：`step(genStep)` → `decider(new ToolCallingDecider(), "tool-router")`，记录 `genNode`
  （`lastNode()`）与 `decNode`（`currentBranchDecider()`），返回 `ToolSelectorStage`。
- `tool(...)`：`addStepNode(tool)` 加入工具节点，`link(decNode, toolNode, new FlowEdge(工具名))` 加条件边，
  `link(toolNode, decNode, new FlowEdge(LOOP))` 加工具回边（**LOOP**，见第 4 节），并 `genStep.addToolCallback(tool)`。
- `tools(...)`：对每个工具调用 `tool(...)`；全部处理完后 `link(decNode, genNode, new FlowEdge(LOOP))`、
  `link(decNode, endNode(), new FlowEdge(ToolCallingDecider.END))`，最后调用 `endBranch()` 闭合分支并返回父类型。

> 说明：工具回边必须是 `LOOP` 边——若用普通 wildcard 边，decider→工具 的条件边 + 工具→decider 的 wildcard
> 边会形成「非 LOOP 环」而被 `FlowValidator.validateNoIllegalCycles` 拒绝；且工具是 Step 节点，运行时只能沿
> wildcard 或 `LOOP` 出边路由。工具节点用 `addStepNode` 而非 `on().to()` 直接加入，避免 `to()` 把工具节点
> 累积进分支帧的 `closedTails`，进而让后续 `end()` 产生多余的「工具→END」wildcard 边。

### 4. 循环回边与保护

- `ToolCallingDecider` 回到模型的值改为 `FlowEdge.LOOP`（即 `"LOOP"`），替代原 `"llm"`，使「回 LLM」与
  Flow 的循环回边语义统一；`end` 保持 `"end"`。
- 语法糖用 `link(decNode, genNode, new FlowEdge(LOOP))` 加回边，Flow 的 `advanceLoopCounter` 据此识别循环并
  计数，默认上限 20（`DEFAULT_LOOP_MAX_ITERATIONS`）。

理由：`ToolCallingDecider.LLM = "llm"` 与 `FlowEdge.LOOP = "LOOP"` 不一致，导致 `findNextNode` 无法路由回
LLM、`advanceLoopCounter` 无法计数。统一为 `"LOOP"` 后可直接复用 Flow 的循环计数。

> 补充：为让工具节点（Step）沿 `LOOP` 回边返回 decider，`Flow.findNextNode` 需在「无匹配状态、无 wildcard 出边」
> 时回退沿 `LOOP` 出边继续（步骤节点没有 decider 结果，原本只跟 wildcard 出边）。此改动仅影响「只有 LOOP 出边
> 的 Step 节点」这一新场景，不影响既有 loop()/endLoop() 结构（其 LOOP 边出边均来自 decider，已由状态匹配命中）。

备选：不改 `ToolCallingDecider`，而是加 `decNode -"llm"-> genNode` 与 `decNode -"LOOP"-> genNode` 两条边。
可工作但语义冗余，故不取。

### 5. AbstractToolStep 移入 generation

`core/step/AbstractToolStep.java` → `generation/step/AbstractToolStep.java`（与 `ToolChatGenerationStep` 同包），
类体不变。core 的 `pom.xml` 移除 `spring-ai-model`（core 中仅该类使用）。

### 6. ToolChatGenerationStep 动态注册工具

`toolCallbacks` 从 `final List.copyOf` 改为可变 `CopyOnWriteArrayList`，新增：

```java
public void addToolCallback(ToolCallback toolCallback) { ... }
public void addToolCallbacks(List<ToolCallback> toolCallbacks) { ... }
```

builder 的 `toolCallbacks(...)` 仍可用作初始列表，`tools()` 通过 `addToolCallback` 回填。

## Risks / Trade-offs

- **改 `ToolCallingDecider.LLM`** → 需同步更新 `tool-calling-support` 的 spec 与 `ToolCallingDeciderTest`。
  Mitigation：本 change 一并修正，聚焦于「回 LLM = 循环回边」这一语义。
- **暴露 protected 钩子** → 子类可绕过 Stage 约束、拼出非法图。Mitigation：钩子设为 `protected` 并限定语义，
  `build()` 仍走 `FlowValidator` 兜底。
- **可变 toolCallbacks 的线程安全** → `CopyOnWriteArrayList` 保证并发模型调用下的安全迭代。

## Migration Plan

1. 删除 `core/step/AbstractToolStep.java`，`core/pom.xml` 移除 `spring-ai-model`。
2. 新增 `generation/step/AbstractToolStep.java`（原样迁移）。
3. 改造 `ToolChatGenerationStep`（可变工具列表 + `addToolCallback*`）。
4. 修改 `ToolCallingDecider.LLM` 为 `"LOOP"`。
5. 暴露 `AbstractFlowBuilder` 的 protected 钩子。
6. 新增 `ToolClientStage` / `ToolSelectorStage` / `ToolFlowBuilder`。
7. 更新 `tool-calling-support` 相关 spec/测试（`llm` → `LOOP`）。

## Open Questions

- 是否本期支持自定义 `LoopConfig.maxIterations`（当前默认 20）？若支持，需在 `toolClient` 增加配置入口。
- `toolClient` 是否需要暴露 `systemPrompt` / `userPrompt` 等生成选项（当前仅 `chatClient`），或交给 builder 后置？
