# 设计文档：基于 Map 契约的 Step 输入/输出解析重构

## Context

当前执行模型是 `AbstractStep<I, O>` 实现 `Step<I, O>`，其中：

```java
protected abstract O doProcess(I input, FlowContext context) throws StepExecuteException;
```

`I` 是唯一强类型输入，额外业务参数只能在 `doProcess` 内部用 `context.get(...)` 手写读取（如 `EsRetrievalStep` 需要 `query_text`）。目标是把输入/输出映射收敛到 resolver，并让 `doProcess` 变成纯业务方法。

之前尝试的「`Object[]` + 反射定位子类 `doProcess` 多参数方法」因类型擦除、无编译期 override 检查被否决。本方案改用统一的 `Map<String, Object>`：签名单一，`doProcess` 可恢复为标准 abstract 方法，享受编译期 override 检查，且不依赖反射。

## Goals / Non-Goals

**Goals:**

- `doProcess` 以 `Map<String, Object>` 作为唯一输入输出，签名不含 `FlowContext`。
- 输入/输出映射分别由 `InputResolver` / `OutputResolver` 完成。
- 恢复标准 abstract override，去掉反射与字段位置模型。

**Non-Goals:**

- 不引入运行时字节码生成、注解处理器或反射方法查找。
- 不改变 `Flow` 执行引擎、重试逻辑、`FlowContext` 存储结构。
- 不在本次重写各业务步骤的领域逻辑，只迁移签名与 resolver。

## Decisions

### 决策 1：统一 Map 契约，`doProcess` 恢复为标准 abstract override

```java
public abstract class AbstractStep implements Step<Map<String, Object>, Map<String, Object>> {
    protected InputResolver inputResolver;
    protected OutputResolver outputResolver;

    @Override
    public Map<String, Object> resolveInput(FlowContext context) {
        return inputResolver.resolve(context.getAll());
    }

    // 子类实现具体业务，编译器做 override 签名检查
    protected abstract Map<String, Object> doProcess(Map<String, Object> input) throws StepExecuteException;
}
```

- 相比「反射找方法」，这是本方案解决类型安全问题的核心：**签名固定为 Map、标准 override、编译期检查**。
- 备选：`Object[]` + 反射（上一版方案）。被否决。

### 决策 2：`InputResolver` 为 context → 全新输入 Map

```java
public interface InputResolver {
    Map<String, Object> resolve(Map<String, Object> context) throws ResolveInputException;
}
```

- 入参是 context 的快照（`FlowContext.getAll()`），逐字段复制到新 Map 返回，绝不修改入参。
- 缺失必填字段抛 `ResolveInputException`。

### 决策 3：`OutputResolver` 为 `void`，自行写回 context

```java
public interface OutputResolver {
    void resolve(Map<String, Object> outputs, FlowContext context);
}
```

- 入参是 `doProcess` 的返回 Map，resolver 负责把需要保留的键值写回 `FlowContext`。
- 写回目标必须是 `FlowContext`：`FlowContext.getAll()` 返回只读视图，无法作为可变目标。
- 值为 null 的项不写回（`FlowContext` 基于 `ConcurrentHashMap`，不接受 null）。

### 决策 4：`AbstractStep.process` 编排

```java
@Override
public StepStatus process(FlowContext context) throws StepExecuteException {
    int attempts = 0;
    Exception lastException = null;
    while (attempts < retryTimes) {
        try {
            Map<String, Object> input = inputResolver.resolve(context.getAll());
            Map<String, Object> output = doProcess(input);
            resolveOutput(output, context);
            this.status = StepStatus.FINISHED;
            return this.status;
        } catch (Exception e) {
            lastException = e;
            attempts++;
            if (attempts >= retryTimes || !isRetryable(e)) {
                this.status = StepStatus.FAILED;
                throw new StepExecuteException(getName(), e);
            }
        }
    }
    this.status = StepStatus.FAILED;
    throw new StepExecuteException(getName(), lastException);
}
```

- 重试逻辑保持不变，失败仍包装为 `StepExecuteException`。

### 决策 5：默认 Resolver

**`DefaultInputResolver`**：按配置从 context 复制 key（支持 `contextKey -> inputKey` 映射、默认值、必填）。

```java
public class DefaultInputResolver implements InputResolver {
    private final Map<String, String> keyMapping; // contextKey -> inputKey
    private final Map<String, Object> defaults;
    private final Set<String> required;
    private final String stepName;

    public Map<String, Object> resolve(Map<String, Object> context) {
        Map<String, Object> input = new HashMap<>();
        keyMapping.forEach((ctxKey, inKey) -> {
            Object v = context.get(ctxKey);
            if (v == null) v = defaults.get(ctxKey);
            if (v == null && required.contains(ctxKey)) {
                throw new ResolveInputException(stepName, ctxKey, "missing required input");
            }
            input.put(inKey, v);
        });
        return input;
    }
}
```

**`DefaultOutputResolver`**：按 `outputKey -> contextKey` 映射写回；提供 `identity()`（输出 Map 原样写回）。

```java
public class DefaultOutputResolver implements OutputResolver {
    private final Map<String, String> keyMapping; // outputKey -> contextKey

    public Map<String, Object> resolve(Map<String, Object> outputs) {
        Map<String, Object> delta = new HashMap<>();
        keyMapping.forEach((outKey, ctxKey) -> delta.put(ctxKey, outputs.get(outKey)));
        return delta;
    }
}
```

复杂场景（如 `ChunkTextInputResolver`、`ChunkEmbeddingOutputResolver`）继续实现 `InputResolver`/`OutputResolver` 接口，自行完成转换。

### 决策 6：控制流与工具步骤适配

- `StartStep` / `EndStep` / `ParallelStartStep` / `ParallelEndStep`：`doProcess` 返回空 Map；resolver 可 no-op。
- `AbstractToolStep`：输入 Map 含 `tool_args`；`doProcess` 用输入 Map 构建 `ToolContext` 后调用 `call`，返回 `{tool_result: ...}`。
- 这些在 tasks 中单独列迁移项。

## Risks / Trade-offs

- **Map 弱类型**：`Map<String, Object>` 的值仍是 `Object`，字段类型只能靠 resolver 运行期断言，编译期无法校验具体字段类型。→ 接受这一取舍（换取签名统一、无反射）；在 resolver 内做显式类型校验并抛 `ResolveInputException`。
- **key 约定分散**：输入/输出 key 由各 resolver 维护，缺少全局统一。→ 建议用常量类集中管理常用 key（如 `FlowContextKeys`）。
- **输出 resolver 无法读 context**：对称契约只给 `outputs`。像「把向量回填到 chunk」这类需要读原 context 的逻辑，需上移到 `doProcess`（输入 Map 已可带 chunks）。→ 见 Open Questions，实现该类 resolver 时确认。
- **破坏性变更面大**：所有 `AbstractStep` 子类需迁移。→ 分模块迁移，编译期即可定位全部受影响点。

## Migration Plan

1. 在 `aimi-rag-core` 重构 `InputResolver`、`OutputResolver`、`DefaultInputResolver`、`DefaultOutputResolver`、`AbstractStep`（不引入 `InputField`/`OutputField`）。
2. 更新 core 内置步骤（Start/End/Parallel/Tool/Generation）。
3. 依次迁移 `aimi-rag-ingest`、`aimi-rag-query`、`aimi-rag-embedding`、`aimi-rag-es`、`aimi-rag-generation`、`aimi-rag-mineru`：`doProcess` 改 Map 契约，原 `context.get(...)` 上移为输入字段。
4. 同步迁移受影响单测与集成测试。
5. 回滚策略：源码级重构，分支保护；编译 + 全量测试通过后合入，不提供运行时回滚。

## Open Questions

（实现阶段已定稿）

- **输出 resolver 写回方式**：`void resolve(Map outputs, FlowContext context)`，由 resolver 直接写回；`ChunkEmbeddingOutputResolver` 所需分块由输入解析器透传到 `doProcess` 输出 Map，再随输出交给 resolver。
- **默认 resolver 配置粒度**：`DefaultInputResolver` 提供 `of(stepName, keys...)`（原 key 复制）、`builder`（`map`/`defaultValue`/`required`）、`copyAll`（全量复制，供生成步骤占位符使用）、`first`（首个可用 key）；`DefaultOutputResolver` 提供 `identity()` 与 `builder().map(outputKey, contextKey)`。
- **null 输出**：默认 output resolver 跳过 null 值，以适配基于 `ConcurrentHashMap` 的 `FlowContext`。
