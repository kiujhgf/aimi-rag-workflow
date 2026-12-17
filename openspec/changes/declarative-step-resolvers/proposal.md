# Proposal: 基于 Map 契约的 Step 输入/输出解析重构

## Why

当前 `Step` 的执行模型是 `doProcess(I input, FlowContext context)`：只暴露一个强类型输入 `I`，其余参数靠 `doProcess` 内部手动 `context.get(...)` 取用（例如 `EsRetrievalStep` 同时需要 `query_vector` 与 `query_text`）。这带来三个问题：

1. 输入/输出映射逻辑分散在各步骤内部，无法复用，也没有统一契约；
2. `doProcess` 持有整个 `FlowContext` 的读写权限，边界不清，容易误用；
3. 参数缺失/类型错误要到运行期才暴露。

此前尝试的「父类用 `Object[]` / 反射定位子类 `doProcess` 多参数方法」方案存在类型擦除（`List<Message>` 只能看到 `List`）、无编译期 override 检查等类型安全问题。现改为统一的 `Map<String, Object>` 契约：签名单一、标准 override 可获得编译期检查、不再依赖反射。

## What Changes

- **`doProcess` 统一为 Map 输入输出（**BREAKING**）**：`doProcess(Map<String, Object> input)` 返回 `Map<String, Object>`，签名 SHALL NOT 包含 `FlowContext`。
- **`InputResolver` 改为 Map→Map（**BREAKING**）**：`Map<String, Object> resolve(Map<String, Object> context)`，把 context 中需要的字段复制到一个全新 Map 返回。
- **`OutputResolver` 改为 void 写回（**BREAKING**）**：`void resolve(Map<String, Object> outputs, FlowContext context)`，把输出 Map 中需要保留的键值写回 context。
- **移除反射/字段位置匹配模型（**BREAKING**）**：不再需要 `InputField`/`OutputField` 字段位置描述与构造期方法匹配；`doProcess` 通过标准 abstract override 实现。
- **`AbstractStep` 以 Map 实现 `Step`（**BREAKING**）**：`resolveInput()` 返回输入 Map，`resolveOutput()` 交由 resolver 写回 context；输入/输出映射全部交给 resolver。

## Capabilities

### New Capabilities

- `aimi-rag-core`: Step / AbstractStep / InputResolver / OutputResolver 的 Map 契约执行模型。

### Modified Capabilities

（无。仓库尚无 `openspec/specs/` 基线能力，本次为首次引入 core 能力规范。）

## Impact

- **aimi-rag-core**：重构 `Step`、`AbstractStep`、`InputResolver`、`OutputResolver`、`DefaultInputResolver`、`DefaultOutputResolver`；不再引入 `InputField`/`OutputField`。
- **aimi-rag-ingest / aimi-rag-query / aimi-rag-generation / aimi-rag-embedding / aimi-rag-es / aimi-rag-mineru**：所有继承 `AbstractStep` 的步骤需迁移 `doProcess` 为 Map 契约，并把原 `context.get(...)` 取参逻辑上移到 resolver。
- **测试**：core 及受影响模块的 Step 单测、集成测试需同步迁移。
