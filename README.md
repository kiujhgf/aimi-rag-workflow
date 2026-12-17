# aimi-rag-workflow

基于 **JGraphT 有向图** 的可编排 RAG（Retrieval-Augmented Generation）工作流引擎。用声明式 DSL 把「摄取 → 分块 → 向量化 → 存储 → 检索 → 生成」等步骤串成一张可执行的流程，支持分支、循环、并发、错误路由及任意嵌套，运行时可观测、可持久化。

## 特性

- **声明式 Flow DSL**：`FlowBuilder` 用「阶段（Stage）视图」在编译期约束合法编排顺序
- **图执行引擎**：节点 + 边的有向图执行，支持条件分支、循环、并发（多分支并行 + 上下文合并）
- **任意层嵌套**：loop / parallel / branch 可互相嵌套，循环计数按激活重置
- **错误路由**：`onFailure` / `onFailureToEnd` / `onFailureToLoopStart` 将失败定向到指定节点或结束
- **统一的 Step 契约**：`Map<String, Object>` 输入输出，通过 `InputResolver` / `OutputResolver` 解耦字段映射
- **可插拔能力模块**：向量存储（ES）、嵌入、LLM 生成、日志持久化、Spring Boot 自动装配

## 模块结构

| 模块 | 说明 |
|------|------|
| `aimi-rag-core` | 核心：`Flow` / `Step` / `FlowBuilder` DSL / `FlowValidator` |
| `aimi-rag-ingest` | 摄取：输入、分块、存储等 Step |
| `aimi-rag-query` | 查询：检索类 Step |
| `aimi-rag-es` | Elasticsearch 向量存储 / 检索 |
| `aimi-rag-embedding` | 向量嵌入 |
| `aimi-rag-open-ai` | OpenAI 客户端 |
| `aimi-rag-generation` | LLM 生成（对话 / 结构化输出 / 工具调用） |
| `aimi-rag-log` | 流程执行日志持久化（纯 Java 库） |
| `aimi-rag-log-spring-boot-starter` | 日志持久化的 Spring Boot 自动装配 |
| `aimi-rag-mineru` | MinerU 文档解析 |
| `aimi-rag-integration-test` | 端到端集成测试 |

## 环境要求

- JDK 21
- Maven 3.8+

依赖 Spring AI `1.0.0-SNAPSHOT` 与 Spring Boot `3.5.x`（快照仓库已在根 `pom.xml` 配置）。

## 快速开始

```bash
# 全量构建
mvn clean install

# 只跑核心模块测试
mvn -pl aimi-rag-core test
```

## 核心概念

### Flow / FlowNode / FlowEdge

一条流程是一张 `DirectedPseudograph`，顶点是 `FlowNode`（包装一个 `Step` 或一个 `FlowDecider`），边是 `FlowEdge`（携带状态标记）。`Flow` 负责按图执行并驱动上下文流转。

### Step

最小执行单元，实现 `Step<I, O>`。内置基类 `AbstractStep` 统一采用 `Map<String, Object>` 契约：

```java
public class UppercaseStep extends AbstractStep {
    public UppercaseStep() {
        super(DefaultInputResolver.of("uppercase", "text"),
              DefaultOutputResolver.identity());
    }

    @Override public String getName() { return "uppercase"; }
    @Override public StepType getType() { return StepType.CUSTOM; }

    @Override
    protected Map<String, Object> doProcess(Map<String, Object> input) {
        return Map.of("upper", ((String) input.get("text")).toUpperCase());
    }
}
```

- `InputResolver`：从上下文把字段映射进独立的输入 Map
- `OutputResolver`：把 `doProcess` 输出写回上下文

### FlowContext

线程安全的上下文，作为 `Step` 之间共享数据的载体：

```java
FlowContext context = FlowContext.create();
context.set("text", "hello");
context.setIfAbsent("key", "value");
context.get("text");
context.incrementCounter("count");
```

### FlowDecider

条件判断函数，返回一个状态字符串用于路由：

```java
FlowDecider decider = ctx -> ctx.<String>get("type").equals("A") ? "A" : "B";
```

## FlowBuilder DSL

完整的 FlowBuilder DSL 编排指南见 [docs/flow-builder-dsl.md](docs/flow-builder-dsl.md)。

## 构建与测试

```bash
mvn clean install       # 全量构建
mvn -pl aimi-rag-core test    # 核心模块测试
```
