# aimi-rag-core Map 契约 Step 输入/输出解析规范

## ADDED Requirements

### Requirement: doProcess 统一 Map 输入输出

具体步骤 SHALL 以 `Map<String, Object>` 作为 `doProcess` 的输入与输出类型，且方法签名 SHALL NOT 包含 `FlowContext` 参数。

#### Scenario: Map 输入

- **WHEN** 一个步骤声明 `doProcess(Map<String, Object> input)`
- **THEN** 该方法不包含 `FlowContext` 参数
- **AND** 输入类型为 `Map<String, Object>`

#### Scenario: Map 输出

- **WHEN** `doProcess` 执行完成
- **THEN** 返回 `Map<String, Object>` 作为输出

#### Scenario: 无业务输入的控制流步骤

- **WHEN** 控制流步骤无需业务输入
- **THEN** `doProcess` 仍接收一个（可能为空的）输入 Map
- **AND** 返回一个（可能为空的）输出 Map

### Requirement: InputResolver 生成独立输入 Map

`InputResolver` SHALL 提供 `Map<String, Object> resolve(Map<String, Object> context)`，把 context 中需要的字段复制到一个全新的 Map 并返回，SHALL NOT 修改传入的 context。

#### Scenario: 返回全新 Map 且不改原 context

- **WHEN** `inputResolver.resolve(context)` 被调用
- **THEN** 返回一个新的 Map 实例
- **AND** 传入的 context 不被修改

#### Scenario: 只复制需要的字段

- **GIVEN** context 中存在 `query_vector`、`query_text` 以及无关字段
- **WHEN** resolver 声明需要 `query_vector` 与 `query_text`
- **THEN** 返回的 Map 包含 `query_vector` 与 `query_text`
- **AND** 返回的 Map 不包含无关字段

#### Scenario: 必填字段缺失报错

- **GIVEN** 某个必填字段在 context 中缺失
- **WHEN** resolver 解析输入
- **THEN** 抛出 `ResolveInputException`

#### Scenario: 应用默认值

- **GIVEN** 某字段在 context 中缺失且 resolver 配置了默认值
- **WHEN** resolver 解析输入
- **THEN** 返回 Map 中该字段的值为默认值

### Requirement: OutputResolver 把输出写回 context

`OutputResolver` SHALL 提供 `void resolve(Map<String, Object> outputs, FlowContext context)`，接收 `doProcess` 的输出 Map，并负责把需要保留的键值写回 context。

#### Scenario: 单键写回

- **GIVEN** `doProcess` 返回 `{result: value}`，output resolver 将 `result` 映射到 `retrieval_result`
- **WHEN** `outputResolver.resolve(outputs, context)` 被调用
- **THEN** context 中 `retrieval_result` 的值为 `value`

#### Scenario: 多键写回

- **GIVEN** 输出 Map 含多个键，且 resolver 映射到多个 context key
- **WHEN** `outputResolver.resolve(outputs, context)` 被调用
- **THEN** context 中包含全部映射结果

#### Scenario: null 值不写回

- **GIVEN** 输出 Map 中某个键的值为 null
- **WHEN** `outputResolver.resolve(outputs, context)` 被调用
- **THEN** context 不写入该键（`FlowContext` 不接受 null 值）

### Requirement: 映射统一由 resolver 执行

`AbstractStep` SHALL 把输入映射交给 `inputResolver`、输出映射交给 `outputResolver`；`doProcess` SHALL NOT 直接读写 `FlowContext`。

#### Scenario: 业务方法不接触 context

- **WHEN** 一个步骤执行 `doProcess`
- **THEN** 其输入全部来自 `inputResolver` 返回的 Map
- **AND** 其输出全部经 `outputResolver` 写回 context

### Requirement: AbstractStep 以 Map 实现 Step

`AbstractStep` SHALL 以 `Map<String, Object>` 作为输入/输出语义实现 `Step`，`resolveInput(FlowContext)` 返回 `inputResolver` 的解析结果，`resolveOutput(Map, FlowContext)` 交由 `outputResolver` 写回 context。

#### Scenario: resolveInput 返回输入 Map

- **WHEN** 调用 `AbstractStep` 子类的 `resolveInput(context)`
- **THEN** 返回 `inputResolver.resolve(context.getAll())` 的结果

#### Scenario: resolveOutput 写回 context

- **WHEN** 调用 `AbstractStep` 子类的 `resolveOutput(output, context)`
- **THEN** 由 `outputResolver.resolve(output, context)` 完成写回

### Requirement: 默认 Resolver 行为

系统 SHALL 提供 `DefaultInputResolver` 与 `DefaultOutputResolver` 覆盖常见场景：输入按配置复制指定 key（支持默认值/必填校验），输出按 key 映射写回。

#### Scenario: 默认输入复制指定 key

- **GIVEN** `DefaultInputResolver` 配置了 key `source_text`
- **WHEN** 解析 context
- **THEN** 返回的 Map 包含 `source_text`

#### Scenario: 默认输出按映射写回

- **GIVEN** `DefaultOutputResolver` 配置 `texts -> chunks`
- **WHEN** 输出 Map 含 `texts`
- **THEN** 返回 `{chunks: <texts 的值>}`
