package io.github.aimi.rag.workflow.core.flow.stage;

import io.github.aimi.rag.workflow.core.flow.ContextMerger;
import io.github.aimi.rag.workflow.core.flow.LoopConfig;
import io.github.aimi.rag.workflow.core.model.FlowDecider;
import io.github.aimi.rag.workflow.core.step.Step;

import java.util.concurrent.ExecutorService;

/**
 * 循环阶段：循环体内可继续追加步骤或嵌套结构，退出用 {@link #endLoop()}。
 *
 * @param <P> 结束循环后返回的父流程类型（仍是同一个实例）
 */
public interface LoopStage<P> {

    LoopStage<P> step(Step<?, ?> step);

    BranchStage<P> decider(FlowDecider decider, String name);

    LoopStage<P> loop(FlowDecider decider);

    LoopStage<P> loop(FlowDecider decider, LoopConfig config);

    ParallelStage<P> parallel();

    ParallelStage<P> parallel(ExecutorService executor, ContextMerger merger);

    LoopStage<P> onFailure(Step<?, ?> errorStep);

    LoopStage<P> onFailureToEnd();

    LoopStage<P> onFailureToLoopStart();

    LoopStage<P> onFailureToLoopStart(Step<?, ?> errorHandler);

    P endLoop();
}
