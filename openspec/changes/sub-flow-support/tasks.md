# 开发计划：子流程机制与 toolChat 封装

## 1. core：子流程机制

- [ ] 1.1 新增 `SubFlowStep`（`extends AbstractStep<Void, Void>`，位于 core/flow 包）
- [ ] 1.2 `SubFlowStep` 实现隔离 FlowContext + `inputKeys`/`outputKeys` 映射
- [ ] 1.3 `SubFlowStep` 提供 `inheritListeners`（去重注入父监听器）
- [ ] 1.4 `Flow.execute` 主循环检测 `SubFlowStep` 并注入监听器
- [ ] 1.5 `SubFlowStep` 元数据：name / `StepType.CUSTOM` / 可配置 category（默认 QUERY）

## 2. generation：toolChat 线性化

- [ ] 2.1 改造 `ToolCallingDecider`：answer 存在→`end`，否则→`LOOP`
- [ ] 2.2 新增 `ToolExecutionStep`：一轮执行全部 tool_calls，回灌 `ToolResponseMessage`
- [ ] 2.3 `ToolExecutionStep` 逐条记录工具调用日志
- [ ] 2.4 新增 `ToolChatFlow`：构建 loop 子 Flow 并包装为 `SubFlowStep`

## 3. 测试

- [ ] 3.1 `SubFlowStep`：输入/输出映射
- [ ] 3.2 `SubFlowStep`：监听器冒泡到父监听器
- [ ] 3.3 `SubFlowStep`：子流程独立 EXECUTION_ID
- [ ] 3.4 `ToolCallingDecider` 改造后分支
- [ ] 3.5 `ToolExecutionStep`：多工具一轮执行 + 空跳过
- [ ] 3.6 `ToolChatFlow` 端到端假工具循环
- [ ] 3.7 循环超限抛 `FlowException`

## 4. 验证

- [ ] 4.1 `mvn test -pl aimi-rag-core`
- [ ] 4.2 `mvn test -pl aimi-rag-generation`

## 5. 收尾

- [ ] 5.1 更新 TECH_DEBT TD-001 进展说明
