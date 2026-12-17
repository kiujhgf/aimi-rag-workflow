package io.github.aimi.rag.workflow.core.flow.stage;

import io.github.aimi.rag.workflow.core.flow.ContextMerger;
import io.github.aimi.rag.workflow.core.flow.LoopConfig;
import io.github.aimi.rag.workflow.core.model.FlowDecider;
import io.github.aimi.rag.workflow.core.step.Step;

import java.util.concurrent.ExecutorService;

/**
 * 并发阶段：{@link #on()} 分隔分支，退出用 {@link #endParallel()}。
 *
 * @param <P> 结束并发后返回的父流程类型（仍是同一个实例）
 */
public interface ParallelStage<P> {

    ParallelStage<P> step(Step<?, ?> step);

    BranchStage<P> decider(FlowDecider decider, String name);

    LoopStage<P> loop(FlowDecider decider);

    LoopStage<P> loop(FlowDecider decider, LoopConfig config);

    ParallelStage<P> parallel();

    ParallelStage<P> parallel(ExecutorService executor, ContextMerger merger);

    ParallelStage<P> onFailure(Step<?, ?> errorStep);

    ParallelStage<P> onFailureToEnd();

    ParallelStage<P> on();

    P endParallel();
}
