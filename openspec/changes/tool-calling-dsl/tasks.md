## 1. core：扩展钩子与 Tool 解耦

- [x] 1.1 `AbstractFlowBuilder` 暴露 `protected FlowNode lastNode()` 访问器
- [x] 1.2 `AbstractFlowBuilder` 暴露 `protected FlowNode currentBranchDecider()`
- [x] 1.3 `AbstractFlowBuilder` 将 `connect(FlowNode, FlowNode, FlowEdge)` 提升为 `protected void link(...)`
- [x] 1.4 `AbstractFlowBuilder` 将 `endNode()` 提升为 `protected`
- [x] 1.5 删除 `core/step/AbstractToolStep.java`
- [x] 1.6 `aimi-rag-core/pom.xml` 移除 `spring-ai-model` 依赖

## 2. generation：Tool 基础设施移入与改造

- [x] 2.1 新增 `generation/step/AbstractToolStep.java`（原样迁移，行为不变）
- [x] 2.2 `ToolChatGenerationStep` 的 `toolCallbacks` 改为 `CopyOnWriteArrayList`，新增 `addToolCallback` / `addToolCallbacks`
- [x] 2.3 `ToolCallingDecider.LLM` 常量由 `"llm"` 改为 `FlowEdge.LOOP`（`"LOOP"`）

## 3. generation：toolClient().tools() DSL

- [x] 3.1 新增 `ToolClientStage<P>` 接口（`toolClient(ChatClient)`）
- [x] 3.2 新增 `ToolSelectorStage<P>` 接口（`tool` / `tools`，`tools` 返回父类型 `P`）
- [x] 3.3 新增 `ToolFlowBuilder extends AbstractFlowBuilder<ToolFlowBuilder>`，`create()` 返回 `StartStage<ToolFlowBuilder>`
- [x] 3.4 `toolClient(chatClient)`：加 `ToolChatGenerationStep` 与 `ToolCallingDecider`，记录节点引用，返回选择器阶段
- [x] 3.5 `tools(...)`：每个工具加条件边 + `addToolCallback` 回填；最后加工具回边、LOOP 回边、`end` 边，并调用 `super.endBranch()` 闭合分支

## 4. 测试

- [x] 4.1 `ToolFlowBuilder` 装配图结构：单工具 / 多工具的边（工具名条件边、工具回边、LOOP 回边、end 边）
- [x] 4.2 `ToolChatGenerationStep`：`addToolCallback` 后模型调用携带新增工具
- [x] 4.3 `ToolCallingDecider`：`LOOP` / `end` / 工具名 三分支（更新原 `llm` 断言）
- [x] 4.4 端到端：假工具 + 两轮循环，校验 Step 监听器逐节点触发
- [x] 4.5 循环超限：返回 `FlowException`

## 5. 收尾

- [x] 5.1 更新 `tool-calling-support` 的 spec / tasks（`llm` → `LOOP`）
- [x] 5.2 `mvn -pl aimi-rag-core test`
- [x] 5.3 `mvn -pl aimi-rag-generation test`
