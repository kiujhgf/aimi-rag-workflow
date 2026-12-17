# 开发任务：基于 Map 契约的 Step 输入/输出解析重构

## 1. Resolver 接口与默认实现重构

- [x] 1.1 重构 `InputResolver`：`Map<String, Object> resolve(Map<String, Object> context)`
- [x] 1.2 重构 `OutputResolver`：`Map<String, Object> resolve(Map<String, Object> outputs)`
- [x] 1.3 重构 `DefaultInputResolver`：按 key 复制 + 默认值 + 必填校验（`contextKey -> inputKey`）
- [x] 1.4 重构 `DefaultOutputResolver`：按 key 映射写回 + `identity()`

## 2. AbstractStep 重构

- [x] 2.1 将 `AbstractStep` 改为实现 `Step<Map<String, Object>, Map<String, Object>>`
- [x] 2.2 `resolveInput()` 返回 `inputResolver.resolve(context.getAll())`
- [x] 2.3 重构 `process()`：`resolve` → `doProcess(Map)` → `outputResolver.resolve` → `context.set`，保留重试逻辑
- [x] 2.4 声明 `protected abstract Map<String, Object> doProcess(Map<String, Object> input)`；移除反射/字段描述相关代码

## 3. Core 内置步骤迁移

- [x] 3.1 `StartStep`/`EndStep` 改为返回空 Map 的 `doProcess`
- [x] 3.2 `ParallelStartStep`/`ParallelEndStep` 改为返回空 Map 的 `doProcess`
- [x] 3.3 `AbstractGenerationStep` 迁移为 Map 契约
- [x] 3.4 `AbstractToolStep` 迁移：输入 Map 含 `tool_args`，`doProcess` 桥接 `ToolContext`，输出 `{tool_result}`

## 4. 业务模块步骤迁移

- [x] 4.1 `aimi-rag-ingest`：迁移 `AbstractInputStep`/`StringInputStep`/`AbstractChunkingStep`/`FixedSizeChunkingStep`/`RecursiveCharacterChunkingStep`/`AbstractStorageStep`/`AbstractIngestEmbeddingStep` 及 resolver
- [x] 4.2 `aimi-rag-query`：迁移 `AbstractQueryEmbeddingStep`/`AbstractRetrievalStep` 及 resolver
- [x] 4.3 `aimi-rag-embedding`：迁移 `OpenAiEmbeddingBaseStep`/`IngestOpenAiEmbeddingStep`/`QueryOpenAiEmbeddingStep`
- [x] 4.4 `aimi-rag-es`：迁移 `EsRetrievalStep`（`query_text` 上移为输入字段）/`EsStorageStep`
- [x] 4.5 `aimi-rag-generation`：迁移 `ChatGenerationStep`/`ToolChatGenerationStep`/`StructuredChatGenerationStep`
- [x] 4.6 `aimi-rag-mineru`：迁移 `MineruParseStep`

## 5. 测试

- [x] 5.1 新增 `DefaultInputResolver` 单测（复制/默认值/必填缺失）
- [x] 5.2 新增 `DefaultOutputResolver` 单测（单键/多键/identity）
- [x] 5.3 新增 `AbstractStep` 单测（Map 输入输出、输出写回 context、重试）
- [x] 5.4 迁移 core 现有 Step 测试（`AbstractStepRetryTest`/`StartStepTest`/`EndStepTest` 等）
- [x] 5.5 迁移各模块受影响测试，保证 `mvn test` 全量通过
