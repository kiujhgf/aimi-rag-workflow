# 开发计划：工具即 Step（Tool Calling）

## 1. core 基础设施

- [ ] 1.1 `StepType` 新增 `TOOL`
- [ ] 1.2 新增 `AbstractToolStep`（`extends AbstractStep<String,String>` + `implements ToolCallback`）
- [ ] 1.3 `AbstractToolStep` 实现 `doProcess` 的 `FlowContext → ToolContext` 桥接
- [ ] 1.4 默认 input/output resolver（工具名 / `tool_result`）
- [ ] 1.5 元数据：`getName`=工具名、`getType`=`TOOL`、`getCategory`=可覆盖（默认 `QUERY`）、`getInputType`=`String`

## 2. generation 工具生成

- [ ] 2.1 新增 `ToolGenerationResult`（chatResponse / messages / pendingToolCalls / answer）
- [ ] 2.2 新增 `ToolChatGenerationStep`（关闭内部循环，写 `messages` / `tool_calls` / `answer`）
- [ ] 2.3 Builder 支持 `tools(ToolCallback...)` 与 `tools(AbstractToolStep...)`，prompt/记忆选项与 `ChatGenerationStep` 对齐
- [ ] 2.4 新增 `ToolCallingDecider`（回灌结果 / 派发工具 / `LOOP` / `end`）

## 3. 编排与示例

- [ ] 3.1 提供工具循环的 `FlowBuilder` 装配示例（含 LOOP 边与 `LoopConfig`）
- [ ] 3.2 （可选）封装 `ToolCallingFlow` 便捷装配器，减少样板

## 4. 测试

- [ ] 4.1 `AbstractToolStep` 作为 Step：输入/输出/异常包装
- [ ] 4.2 `AbstractToolStep` 作为 ToolCallback：`call` 重载委托
- [ ] 4.3 `ToolChatGenerationStep`：有/无 tool_calls 的上下文写入
- [ ] 4.4 `ToolCallingDecider`：派发 / 回灌 / `LOOP` / `end` 分支
- [ ] 4.5 端到端假工具循环（多轮、多工具顺序执行）
- [ ] 4.6 循环超限抛 `FlowException`

## 5. 验证

- [ ] 5.1 `mvn test -pl aimi-rag-core`
- [ ] 5.2 `mvn test -pl aimi-rag-generation`

## 6. 收尾

- [ ] 6.1 更新 TECH_DEBT TD-005 进展说明
