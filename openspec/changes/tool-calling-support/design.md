# 设计：工具即 Step（Tool Calling）

## 1. 模块结构

```
aimi-rag-core/src/main/java/io/github/aimi/rag/workflow/core/
├── model/StepType.java            # 新增 TOOL
└── step/AbstractToolStep.java     # 新增（双视图）

aimi-rag-generation/src/main/java/io/github/aimi/rag/workflow/generation/step/
├── ToolChatGenerationStep.java    # 新增（LLM 节点，关闭内部循环）
├── ToolGenerationResult.java      # 新增（doProcess 返回载体）
└── ToolCallingDecider.java        # 新增（FlowDecider 实现）
```

## 2. AbstractToolStep（core）

`extends AbstractStep<String, String> implements ToolCallback`，双视图核心：

| 成员 | 值 |
|------|----|
| `getName()` | `toolDefinition.name()` |
| `getType()` | `StepType.TOOL` |
| `getCategory()` | `FlowCategory.QUERY`（可构造覆盖） |
| `getInputType()` | `String.class`（JSON 参数） |
| 默认输入 | `ByKeyOrDefaultResolver(工具名, String.class, null)` |
| 默认输出 | `DefaultOutputResolver("tool_result")` |

```java
public abstract class AbstractToolStep extends AbstractStep<String, String> implements ToolCallback {

    private final ToolDefinition toolDefinition;

    protected AbstractToolStep(ToolDefinition toolDefinition) {
        this(toolDefinition, defaultInputResolver(toolDefinition), defaultOutputResolver());
    }

    protected AbstractToolStep(ToolDefinition toolDefinition,
                               InputResolver<String> inputResolver,
                               OutputResolver<String> outputResolver) {
        super(inputResolver, outputResolver);
        this.toolDefinition = Objects.requireNonNull(toolDefinition, "toolDefinition must not be null");
    }

    // ── ToolCallback 视图：被模型 / ToolCallingManager 调用 ──
    @Override public ToolDefinition getToolDefinition() { return toolDefinition; }
    @Override public String call(String toolInput) { return call(toolInput, null); }
    @Override public String call(String toolInput, ToolContext toolContext) {
        return executeTool(toolInput, toolContext);
    }

    // ── Step 视图：被 Flow.execute() 调用 ──
    @Override
    protected String doProcess(String toolInput, FlowContext context) {
        return call(toolInput, ToolContext.from(context.getAll()));   // FlowContext → ToolContext 桥接
    }

    @Override public Class<String> getInputType() { return String.class; }
    @Override public String getName() { return toolDefinition.name(); }
    @Override public StepType getType() { return StepType.TOOL; }
    @Override public FlowCategory getCategory() { return FlowCategory.QUERY; }

    protected abstract String executeTool(String toolInput, ToolContext toolContext);
}
```

两条调用链同源到 `executeTool`：
- **模型侧**：`ToolCallback.call(toolInput[, toolContext])` → `executeTool`
- **Flow 侧**：`Flow.execute()` → `process()` → `doProcess()` → `call()` → `executeTool`

`executeTool` 抛出的异常由 `AbstractStep.process` 统一包装为 `StepExecuteException`，
沿用既有重试（`retryTimes`/`retryableExceptions`）与 ERROR 边错误路由。

## 3. ToolChatGenerationStep（generation）

`extends AbstractStep<String, ToolGenerationResult>`，保持 `ChatGenerationStep` 的
prompt / 记忆 / 历史能力（同款 builder 选项），新增工具能力。

### 3.1 执行流程

```
input(conversationId)
   ▼
messages = context["messages"]（为空则按 systemPrompt/userPrompt 组装，含 {key} 占位符）
   ▼
chatClient.prompt()
        .messages(messages)
        .toolCallbacks(tools)                       // AbstractToolStep 也是 ToolCallback
        .options(internalToolExecutionEnabled(false))
        .call().chatResponse()                      // 原始响应，不执行工具
   ▼
assistant = response.getResult().getOutput()
   ├─ assistant.hasToolCalls() → pendingToolCalls = assistant.getToolCalls()
   └─ 否则                     → answer = assistant.getText()
   ▼
writeOutput：messages / tool_calls / answer
```

### 3.2 返回值与上下文写入

`ToolGenerationResult` 记录 `ChatResponse`、累积 `messages`、待执行 `tool_calls` 与最终 `answer`。
`writeOutput` 覆写为多键写入（不走单一 outputResolver）：

| 上下文键 | 内容 |
|----------|------|
| `messages` | 本轮累积消息（System/User/Assistant，含带 tool_calls 的 assistant） |
| `tool_calls` | 待执行 `List<AssistantMessage.ToolCall>`（final 时为空） |
| `answer` | 最终文本（final 时有值） |

## 4. ToolCallingDecider（generation）

`implements FlowDecider`，作为循环路由器，同时承担结果回灌：

```
decide(context):
  1. 若存在 tool_result（上一 ToolStep 产出）：
       追加 ToolResponseMessage(toolCallId, name, result) 到 messages
       清空 tool_result
  2. 若 tool_calls 非空：
       弹出首个 → 写 tool_args(JSON) 与 current_tool_call → 返回 工具名
  3. 否则：
       若 answer 存在 → 返回 "end"
       否则          → 返回 "LOOP"      // 回到 LLM 进行下一轮
```

> 说明：把「结果回灌」放在 decider 中可减少专用节点数量；如后续需要更强可观测性，
> 可拆成独立 `ToolResultAggregateStep`。

## 5. 图结构

```
        ┌──────────────────────── LOOP ─────────────────────────┐
        │                                                       │
        ▼                                                       │
  ToolChatGenerationStep                                        │
        │                                                       │
        ▼                                                       │
  ToolCallingDecider ──(工具名 A)──► ToolStep A ─┐               │
        │                                        │               │
        ├──(工具名 B)──► ToolStep B ─────────────┤               │
        │                                        │               │
        ├──("LOOP")──────────────────────────────┴───────────────┘
        │
        └──("end")──► END
```

- `ToolChatGenerationStep` 与 decider 之间为普通顺序边；
- decider → 各 `ToolStep` 为条件边（status = 工具名）；
- 每个 `ToolStep` 出边回到 decider；
- decider → `ToolChatGenerationStep` 的 `"LOOP"` 边为 **LOOP** 边，受 `LoopConfig.maxIterations` 保护。

## 6. 同步 / 顺序语义

- **同步**：所有节点串行执行，`Flow.execute()` 主循环天然同步。
- **顺序**：一轮多个 tool_calls 由 decider 每次弹出一个派发，执行完回到 decider 再派发下一个；
  全部执行完且 `answer` 未就绪时回到 LLM。顺序可预期，不引入并发。
- **并发**（非目标）：后续可用 `ParallelStart/End` 表达静态并行；动态多工具并行需在工具执行节点内部用
  `CompletableFuture`，本期不做。

## 7. 错误处理

| 场景 | 行为 |
|------|------|
| `executeTool` 抛异常 | `AbstractStep` 重试耗尽 → `StepExecuteException` → ERROR 边或流程失败 |
| 模型调用异常 | 沿用 `AbstractStep` 既有机制；`ChatClient` 的异常包装与 advisor 链保留 |
| 循环超限 | `Flow` 抛出 `FlowException`（`maxIterations` 默认 20） |
| 工具名无匹配边 | decider 返回值无对应条件边 → `findNextNode` 返回 null → 流程终止（需在装配时保证工具名与边一致） |

## 8. 记忆与历史

- 保持 `ChatGenerationStep` 的 memory / history advisor 配置（「基本功能一样」）；
- **已知限制**：`ChatHistoryRecordingAdvisor` 只记录最终 assistant，中间 tool 消息不入库；
  工具调用序列的持久化与 tool 角色属于 TD-005 后续范围，本 change 不做。

## 9. 与既有 Step 的关系

- 不改动 `ChatGenerationStep` / `StructuredChatGenerationStep`；
- `AbstractToolStep` 继承 `AbstractStep`，自动获得重试、错误路由、输出解析、监听器、并行分支能力；
- 同一个 `AbstractToolStep` 实例既可传给 `ToolChatGenerationStep.tools(...)` 供模型调用，
  也可作为 FlowNode 交给 `Flow` 执行。

## 10. 测试策略

Mock `ChatModel`，`ChatClient.create(mockChatModel)` 注入：

1. `AbstractToolStep` 作为 Step：输入解析 → `executeTool` → 写 `tool_result`；异常包装为 `StepExecuteException`
2. `AbstractToolStep` 作为 ToolCallback：`call(json)` 与 `call(json, toolContext)` 委托正确
3. `ToolChatGenerationStep`：有 tool_calls 时写 `messages`/`tool_calls` 不写 `answer`；无 tool_calls 时写 `answer` 并清空 `tool_calls`
4. `ToolCallingDecider`：派发 / 回灌 / `LOOP` / `end` 四个分支
5. 端到端：假工具 + 两轮循环（先工具后答案），校验 Step 监听器被逐节点触发
6. 循环超限：返回 `FlowException`
