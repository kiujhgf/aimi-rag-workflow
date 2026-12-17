# 设计：子流程机制与 toolChat 封装

## 1. 模块结构

```
aimi-rag-core/src/main/java/io/github/aimi/rag/workflow/core/flow/
├── Flow.java            # 修改：execute 里注入子流程监听器
└── SubFlowStep.java     # 新增：Flow → Step 适配器

aimi-rag-generation/src/main/java/io/github/aimi/rag/workflow/generation/step/
├── ToolCallingDecider.java   # 改造：循环判断（answer→end / 无→LOOP）
├── ToolExecutionStep.java    # 新增：一轮执行全部工具
└── ToolChatFlow.java         # 新增：构建子 Flow + 包装 SubFlowStep
```

## 2. SubFlowStep（core）

`extends AbstractStep<Void, Void>`，放在 `core/flow` 包（与 `Flow` 同包，便于监听器注入）。

| 成员 | 值 |
|------|----|
| `getName()` | builder 传入的 `name` |
| `getType()` | `StepType.CUSTOM` |
| `getCategory()` | builder 可配置，默认 `QUERY` |
| `getInputType()` | `Void.class` |

```java
public class SubFlowStep extends AbstractStep<Void, Void> {
    private final Flow subFlow;
    private final String name;
    private final Set<String> inputKeys;
    private final Set<String> outputKeys;

    @Override
    protected Void doProcess(Void input, FlowContext parent) {
        FlowContext sub = FlowContext.create();
        inputKeys.forEach(k -> { Object v = parent.get(k); if (v != null) sub.set(k, v); });
        subFlow.execute(sub);
        outputKeys.forEach(k -> { Object v = sub.get(k); if (v != null) parent.set(k, v); });
        return null;
    }

    @Override
    protected void writeOutput(Void output, FlowContext context) {
        // 输出已通过 outputKeys 写回父 context，无需额外处理
    }

    // package-private，供 Flow.execute 注入监听器
    void inheritListeners(List<FlowExecutionListener> parentListeners) {
        for (FlowExecutionListener l : parentListeners) {
            if (!subFlow.getListeners().contains(l)) {
                subFlow.addListener(l);
            }
        }
    }
}
```

### 2.1 隔离语义

- 子流程使用独立 `FlowContext`（`FlowContext.create()`），不与父 context 共享键空间；
- `inputKeys` 控制哪些 key 从父复制到子（仅复制非 null 值）；
- `outputKeys` 控制哪些 key 从子复制回父（仅复制非 null 值）；
- `EXECUTION_ID` 由子 `Flow.execute` 的 `setIfAbsent` 生成新值，子流程独立持久化。

### 2.2 监听器继承

`Flow.execute` 主循环执行 Step 前检测子流程并注入监听器：

```java
if (current.getStep() instanceof SubFlowStep subFlowStep) {
    subFlowStep.inheritListeners(this.listeners);
}
status = current.execute(context);
```

- 子流程内部 step 的 `onStepStart/Success/Failure` 冒泡到父监听器；
- `SubFlowStep` 整体作为父流程的一个节点，也触发一次 start/success（外层语义）；
- `inheritListeners` 用 `contains` 去重，循环中重复执行子流程不会重复累积监听器。

## 3. toolChat 循环线性化

### 3.1 图结构

```
START → ToolChatGenerationStep(LLM) → ToolExecutionStep → decider ──LOOP──► LLM
                                                          decider ──end──► END
```

由 `FlowBuilder` 表达：

```java
FlowBuilder.create()
        .loop(toolChatDecider)
        .step(toolChatGenerationStep)
        .step(toolExecutionStep)
        .endLoop()
        .on("end").to(Flow.END_STEP)
        .build();
```

### 3.2 ToolCallingDecider 改造

从「逐个派发工具」改为「循环判断」：

```java
public String decide(FlowContext context) {
    String answer = context.get(ANSWER_KEY);
    return answer != null ? "end" : "LOOP";
}
```

说明：`loop()/endLoop()` 创建的 decider 带 `loopConfig`，`Flow.execute` 对 `LOOP` 回边计数，
超过 `maxIterations` 抛 `FlowException`，天然限制 LLM 轮数。

### 3.3 ToolExecutionStep（generation）

`extends AbstractStep<Void, Void>`，持有一组 `ToolCallback`（按名解析）。

```java
@Override
protected Void doProcess(Void input, FlowContext context) {
    List<ToolCall> toolCalls = context.get(TOOL_CALLS_KEY);
    if (toolCalls == null || toolCalls.isEmpty()) return null;

    List<ToolResponse> responses = new ArrayList<>();
    for (ToolCall call : toolCalls) {
        String result = resolve(call.name()).call(call.arguments());
        responses.add(new ToolResponse(call.id(), call.name(), result));
        // 逐条记录工具调用日志（logger）
    }
    appendToolResponses(context, responses);   // 追加 ToolResponseMessage 到 messages
    context.set(TOOL_CALLS_KEY, List.of());
    return null;
}
```

- 一轮执行模型返回的全部 tool_calls（顺序执行）；
- 结果聚合为单条 `ToolResponseMessage` 追加到累积消息；
- 每个工具一次日志，保留可观测性。

### 3.4 ToolChatFlow（generation）

```java
public final class ToolChatFlow {

    public static SubFlowStep asStep(ChatClient chatClient,
                                     List<ToolCallback> tools,
                                     ToolChatOptions options) {
        ToolChatGenerationStep llm = ...;
        ToolExecutionStep exec = new ToolExecutionStep(tools);
        ToolCallingDecider decider = new ToolCallingDecider();
        Flow subFlow = FlowBuilder.create()
                .loop(decider, LoopConfig.max(options.maxIterations()))
                .step(llm)
                .step(exec)
                .endLoop()
                .on("end").to(Flow.END_STEP)
                .build();
        return SubFlowStep.builder(subFlow)
                .name("tool-chat")
                .inputKeys("conversation_id", "question")
                .outputKeys("answer")
                .build();
    }
}
```

用户最终形态：

```java
Flow flow = FlowBuilder.create()
        .start()
        .step(ToolChatFlow.asStep(chatClient, List.of(weatherTool, searchTool), opts))
        .end()
        .build();
```

## 4. 错误处理

| 场景 | 行为 |
|------|------|
| 子流程内部 step 失败 | 子 Flow 自身错误路由处理；未处理则抛异常，冒泡到父流程的 `SubFlowStep` 失败 |
| LLM 轮数超限 | 子 Flow 的 `loop` 计数超过 `maxIterations` 抛 `FlowException` |
| 工具执行异常 | `ToolExecutionStep` 内抛异常，由 `AbstractStep` 包装为 `StepExecuteException` |
| inputKeys 缺 key | 跳过（复制非 null 值），不报错 |

## 5. 测试策略

1. `SubFlowStep`：输入映射（父→子）、输出映射（子→父）、监听器冒泡、独立 EXECUTION_ID
2. `ToolCallingDecider` 改造后：answer 存在→`end`，否则→`LOOP`
3. `ToolExecutionStep`：一轮执行多个 tool_calls、回灌 `ToolResponseMessage`、空 tool_calls 跳过
4. `ToolChatFlow` 端到端：假工具两轮循环，最终产出 `answer`
5. 循环超限：`maxIterations` 触发 `FlowException`

## 6. 已知限制

- 子流程固定隔离 FlowContext，不支持共享模式（后续可扩展）
- 工具不再作为独立 Flow 节点，日志粒度为「一个 ToolExecutionStep 节点 + 内部逐条 logger」
- 子流程不支持并行执行（父流程的 parallel 可包含子流程节点，但子流程内部不嵌套 parallel 作为子节点）
