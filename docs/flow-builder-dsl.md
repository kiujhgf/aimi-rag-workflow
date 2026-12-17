# FlowBuilder DSL

`FlowBuilder.create()` 返回 `StartStage`，必须以 `start()` 开头、`end().build()` 结尾。

## 顺序流程

```java
Flow flow = FlowBuilder.create()
        .start()
        .step(step1)
        .step(step2)
        .end()
        .build();

FlowContext result = flow.execute(FlowContext.create());
```

## 条件分支

```java
Flow flow = FlowBuilder.create()
        .start()
        .decider(decider, "route")
        .on("A").to(branchA)
        .on("B").to(branchB)
        .on("*").to(defaultBranch)   // 通配兜底
        .endBranch()
        .end()
        .build();
```

## 循环

```java
Flow flow = FlowBuilder.create()
        .start()
        .loop(loopDecider, LoopConfig.max(10))  // 默认上限 20
        .step(body)
        .endLoop()
        .end()
        .build();
```

循环体通过 `FlowDecider` 返回 `"LOOP"` 决定是否继续；循环计数在每次重新进入时重置，支持嵌套循环。

## 并发

```java
Flow flow = FlowBuilder.create()
        .start()
        .parallel()
        .on()
        .step(branchA)
        .on()
        .step(branchB)
        .endParallel()
        .end()
        .build();
```

各分支并行执行，`ParallelEndStep` 用 `ContextMerger` 合并各分支上下文。

## 错误路由

```java
Flow flow = FlowBuilder.create()
        .start()
        .step(risky).onFailure(handler)          // 失败定向到 handler
        .step(ok).onFailureToEnd()               // 失败直接结束
        .loop(decider)
        .step(inner).onFailureToLoopStart()      // 循环内失败跳到下一轮
        .endLoop()
        .end()
        .build();
```

## 嵌套

loop / parallel / branch 可任意嵌套：

```java
Flow flow = FlowBuilder.create()
        .start()
        .loop(outerDecider)
        .step(outerBody)
        .parallel()
        .on()
        .loop(innerDecider)
        .step(innerBody)
        .endLoop()
        .on()
        .step(innerOther)
        .endParallel()
        .endLoop()
        .end()
        .build();
```
