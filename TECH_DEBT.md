# 未完成任务与技术债务

> 本文件用于集中记录项目中的未完成任务与技术债务，纳入版本控制、随代码一起演进。
>
> **编辑约定**：
>
> - 此文件不会被我（AI 助手）随意改动，仅在用户明确要求时才编辑。
> - 任务完成或取消后，做简短摘要，并填写状态、类型、优先级、提出时间、完成时间，移入文末「已完成」表格。
>
> **概念区分**：
>
> - **未完成任务**：并非技术问题，而是可延后、当前阶段无需立即完成的项。
> - **技术债务**：技术能力不足，无法判定问题是否真实存在，或不知如何修复/解决的项。
>
> **编号进度**（新增条目时直接取下一个，无需通读全文）：
>
> - W：最大 W-009，下一个 W-010
> - TD：最大 TD-008，下一个 TD-009

***

## 未完成任务（Deferred Work）

### W-001 循环多个图（循环子图）

- **模块/位置**：aimi-rag-core（FlowBuilder / Flow）
- **优先级**：中
- **状态**：待处理
- **提出时间**：2026-12-02
- **说明**：方向明确（支持任意子图作为循环单元），属功能增强，可延后实现

### W-009 Prompt 管理

- **模块/位置**：aimi-rag-generation（`ChatGenerationStep` 的 `systemPrompt` / `userPrompt`、`ChatMessageAssembler` 占位符替换）
- **优先级**：中
- **状态**：待处理
- **提出时间**：2026-12-02
- **说明**：当前 prompt 以字符串形式在 Step builder 中硬编码传入，占位符仅由 `ChatMessageAssembler.applyPlaceholders(...)` 基于 `FlowContext` 做简单替换，无集中管理。方向明确（prompt 模板外部化 / 集中管理），属功能增强，可延后实现。后续可考虑：① 模板外部化（配置文件 / 数据库 / 配置中心）与按 name 引用；② 模板版本管理与变更审计；③ 占位符语法增强（默认值、嵌套、条件段落）；④ 与 Flow/skill 的 description 属性（TD-001）统一管理方式。

## 技术债务（Technical Debt）

### TD-001 Flow 嵌套支持（子流程）

- **位置**：aimi-rag-core（Flow / Step）
- **类型**：待明确方案
- **优先级**：中
- **状态**：待处理
- **提出时间**：2026-12-02
- **说明**：初步方案为新增包装 Step（`FlowStep`/`SubFlowStep`）传入 `Flow`，但不确定能否覆盖嵌套 + 循环 / 并行等所有场景，且输入/输出映射、`FlowContext` 共享或隔离、监听器/持久化/错误路由如何衔接尚未明确；另需考虑子流程也可以作为 skill / function call 的方式调用。注意：为了让 skill 等使用，需要添加 skill 相关的属性（比如 description 等）

### TD-004 多模态支持

- **位置**：aimi-rag-mineru（唯一的文件→文本入口）；aimi-rag-ingest、aimi-rag-embedding、aimi-rag-es、aimi-rag-query、aimi-rag-generation（整条链路仅处理文本）
- **类型**：待明确方案（代码与文档未定义多模态的范围、目标形态与实现方式）
- **优先级**：待补充（代码与文档中没有优先级依据）
- **状态**：待处理（代码中尚无多模态实现，也无相关变更记录）
- **提出时间**：2026-12-02
- **说明**：现状——① 非文本入口仅有 `MineruParseStep`，输入 `List<SourceFile>`（文件名+字节），经 MinerU `/file_parse` 解析后只从 `results.<文件名>.md_content` 提取纯文本 `List<String>`，请求固定 `return_md=true`；`mineru-document-parse-step` 提案已明确「不包含」解析后图片/表格本地落盘、多格式产物（docx/html/latex/zip）下载与异步任务。② ingest 链路为纯文本：`InputStep`/`ChunkingStep` 基于 `List<String>`，`Chunk` 仅含文本 `content` + `metadata`，`TextToEmbed.text` 为 `String`，`IngestOpenAiEmbeddingStep` 只对文本调用 OpenAI 嵌入；`precomputed-vector-support` 中的「图像向量」实际是 `name="image"` 的文本向量，而非图像 embedding。③ 存储/检索为纯文本：`StorageItem.getContent()` 返回 `String`，`DefaultStorageItemConverter` 写入 `content` + `_vector`，`SearchResult` 仅有文本 `content` 与 `score`。④ 生成侧 `ChatGenerationStep` 虽原样透传 `List<Message>`，但项目内只构造 `SystemMessage`/`UserMessage` 纯文本消息，未引用 Spring AI 的 `Media`/多模态能力。缺口——图片、PDF 扫描页、音视频均无原生输入与向量化；解析出的 markdown 图片引用未下载/落盘；无图搜文、文搜图等跨模态检索；无多模态 LLM 生成与相关测试；ES 侧无图像字段与多向量 mapping 约定（`<name>_vector` 需调用方自建 mapping）。

### TD-005 Tool calling 实现

- **位置**：aimi-rag-generation（`ChatGenerationStep` / `CompressingChatMemory` / `ChatHistoryRecordingAdvisor`）；aimi-rag-log（`chat_message` / `chat_turn_usage`）
- **类型**：待明确方案
- **优先级**：中
- **状态**：待处理
- **提出时间**：2026-12-02
- **说明**：当前聊天记忆/历史设计明确将 tool calling 列为 Non-Goal，但存在已知限制——① Spring AI 官方 `JdbcChatMemoryRepository` 不支持 tool call 消息：含 tool calls 的 `AssistantMessage` 与 `ToolResponseMessage` 在保存时被静默过滤，检索历史时不会出现；② 自研 `chat_message.message_role` 目前仅规划 `user`/`assistant`/`system`，`CompressingChatMemory` 的摘要/窗口策略也未定义如何容纳 tool 调用序列（function call → tool response → 最终回答）。未来启用 tool calling 时需明确：是改用 Spring AI Session Memory（官方推荐方向，且 `ChatMemory` API 自 2.1.0 起废弃、3.0.0 移除）还是扩展自研 repository 支持 tool 消息类型；以及 `chat_message` 是否需要新增 `tool`/`function` 角色、`chat_turn_usage` 是否需要按 tool 子调用拆分 token 计量。

### TD-006 MCP 支持

- **位置**：aimi-rag-generation（`ChatGenerationStep` 的 advisor 链 / tool callback）；aimi-rag-core（是否新增独立 Step 或组件）
- **类型**：待明确方案
- **优先级**：中
- **状态**：待处理
- **提出时间**：2026-12-02
- **说明**：项目当前无 MCP（Model Context Protocol）接入能力，`ChatGenerationStep` 只做纯文本生成，无法通过标准协议接入外部工具/数据源。Spring AI 提供 `spring-ai-starter-mcp-client` 等 MCP 客户端支持，但接入方案未定——① 是否引入该 starter 及其版本、依赖边界；② MCP tool 如何注册进 `ChatClient`（tool callback）并与现有 advisor 链（`MessageChatMemoryAdvisor` / `ChatHistoryRecordingAdvisor`）协作；③ 是否抽象为独立 `Step`/组件，MCP 的 tools/resources/prompts 如何映射到 `FlowContext` 的输入输出；④ 与 TD-005 的先后关系：MCP 工具调用本质依赖 tool calling，而当前记忆/历史层尚不支持 tool 消息，二者需统筹设计（MCP 落地前可能需先解决 TD-005）。

### TD-007 Human-in-the-Loop（人机协同审批）

- **位置**：aimi-rag-core（`Flow` / `FlowContext` 执行模型）；aimi-rag-generation（工具审批挂载点，依赖 TD-005）
- **类型**：待明确方案
- **优先级**：中
- **状态**：待处理
- **提出时间**：2026-12-02
- **说明**：希望支持「敏感操作（高风险工具调用、内容发布等）执行前人工审批——批准 / 拒绝 / 编辑参数——之后再继续执行」。参考 Spring AI Alibaba 的实现机制，本质是「中断（Interrupt）→ 状态持久化（Checkpoint/Saver）→ 人工决策 → 恢复（Resume）」状态机，而非阻塞线程等待：`HumanInTheLoopHook` 按 `approvalOn` 白名单在工具真正执行前拦截，命中则以 `InterruptionMetadata`（含待审批工具名 / id / 参数）**正常返回**（HTTP 直接响应，服务端无挂起线程），同时把消息历史与待执行 tool call 写入 Saver；人工决策后由业务自定义的恢复接口（框架不内置）用同一 `threadId` 再次 invoke，框架从 checkpoint 恢复续跑。Graph 层另有两种模式：`interruptBefore`（编译期静态断点）与 `InterruptableAction` + `InterruptionMetadata`（节点运行时动态中断），人工反馈作为 state 中的一个 key，由条件边决定「批准→继续 / 拒绝→回退 / 编辑→带新参数重跑」。当前引擎缺口——`Flow.execute()` 是一次性内存循环，`FlowContext` 为一次性 ConcurrentHashMap，方法返回后执行位置即丢失，没有「中断后从断点恢复」原语。待明确——① 执行位置 + `FlowContext` 快照如何持久化、`resume(executionId, feedback)` 入口如何设计；② 短期简化方案（在审批点手动把流程拆成两段：审批前 Flow 以「待审批事项 + 上下文快照」落库后 END，审批后用新 Flow 从快照恢复，不动引擎内核）是否可接受；③ Saver 生产化选型（内存 / Redis / 数据库，需支撑两次请求间任意长间隔与多实例负载均衡，`MemorySaver` 仅限开发）；④ 审批超时 / 作废（如 24h 未审批自动失效）框架不提供，需业务层自行实现；⑤ 与 TD-005 的关系：审批挂载点在高风险 tool call 上，依赖 tool calling 先落地；与 TD-001 的关系：「可恢复的子执行」与 HITL 共享同一套断点续跑基础设施，宜统筹设计。

### TD-008 并行步骤（ParallelStartStep / ParallelEndStep）并发语义检查

- **位置**：aimi-rag-core（`ParallelStartStep`、`ParallelEndStep`、`Flow.executeParallel`、`ContextMerger` / `LastWriteWinsMerger`、`FlowBuilder.parallel(...)`）
- **类型**：待确认问题
- **优先级**：中
- **状态**：待处理
- **提出时间**：2026-12-04
- **说明**：当前 `Flow.executeParallel` 的并发执行语义存在待确认点——现状：每个并行分支用 `FlowContext.create()` 新建**空** context 执行（`executeBranch(branchStart, subContext)`），分支结果经 `CompletableFuture.allOf(...).join()` 阻塞收集，再由 `ParallelEndStep.doProcess` 用默认 `LastWriteWinsMerger` 合并写回 mainContext，`finally` 中 `shutdownExecutor()` 回收线程池。待确认/待明确：
  1. **FlowContext 是否需要副本**：分支拿到的是全新空 context，看不到并行开始前 mainContext 里已有数据；若并行分支需读取上游结果，需改为复制 mainContext 快照（`FlowContext.from(mainContext.getAll())` 或深拷贝），需确认是否为预期行为。
  2. **合并策略是否合理**：默认 `LastWriteWinsMerger` 对同名 key 后写覆盖，合并顺序取决于 `futures` 收集顺序（非确定性），多分支写同一 key 时结果不确定；需确认是否需要更明确的合并策略（冲突检测 / 可配置）。
  3. **线程停止 / 取消 / 暂停时的数据保存**：`join()` 阻塞且无中断/取消处理，`shutdownExecutor()` 立即回收；若主线程被取消、流程暂停或异常中断，分支中间状态与已计算数据会丢失，无法续跑或恢复；与 TD-007（断点续跑 / HITL）共享同一套持久化基础设施，宜统筹设计。

**待办/下一步**：
- 检查并行分支是否确有读取上游 context 的需求，决定是否复制副本
- 明确合并冲突语义，评估 `LastWriteWinsMerger` 是否够用
- 结合 TD-007 评估并行执行的中断 / 取消 / 持久化方案

## 已完成（Completed）

| 编号 | 摘要 | 状态 | 类型 | 优先级 | 提出时间 | 完成时间 |
|------|------|------|------|--------|----------|----------|
| W-002 | 上下文压缩：通过 `CompressingChatMemory` 做 LLM 摘要压缩；重要性/时间衰减、多级记忆未做。 | 已完成 | — | 中 | — | — |
| W-003 | aimi-rag-log 可插拔化：统一为纯 `spring-jdbc`，移除旧 JPA/MyBatis 模块（`refactor-log-spring-jdbc`）。 | 已完成 | — | 中 | — | — |
| W-004 | 会话记忆管理：通过 `MessageChatMemoryAdvisor` + `ChatMemory` 实现多轮记忆。 | 已完成 | — | 中 | — | — |
| W-005 | token 消耗暴露：`ChatHistoryRecordingAdvisor` 记录 tokens 到 `chat_turn_usage`。 | 已完成 | — | 中 | — | — |
| W-006 | LLM 结构化输出：新增 `StructuredChatGenerationStep<T>`，基于 `ChatClient.entity()`。 | 已完成 | — | 中 | — | — |
| W-007 | aimi-rag-log Starter：`LogPersistenceAutoConfiguration` 自动装配 Repository/Listener/建表，Bean 可覆盖、可关闭。 | 已完成 | — | 中 | — | — |
| W-008 | 聊天记忆/历史 Starter：`ChatHistoryAutoConfiguration` 自动装配 Repository + advisor + 建表。 | 已完成 | — | 低 | — | — |
| TD-002 | JdbcChatMemory 去 spring-jdbc：取消（分析后无需修改）。 | 取消 | 待学习调研 | 低 | — | — |
| TD-003 | 历史与记忆区分：记忆走 `ChatMemory`（窗口/压缩），历史走 `chat_message`/`chat_turn_usage` 全量审计。 | 已完成 | 待明确方案 | 低 | — | — |
