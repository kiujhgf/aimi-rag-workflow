package io.github.aimi.rag.workflow.core.flow.stage;

import io.github.aimi.rag.workflow.core.flow.ContextMerger;
import io.github.aimi.rag.workflow.core.flow.LoopConfig;
import io.github.aimi.rag.workflow.core.model.FlowDecider;
import io.github.aimi.rag.workflow.core.step.Step;

import java.util.concurrent.ExecutorService;

/**
 * 分支阶段：决策器之后按状态挂接分支，分支内可继续嵌套结构，但无法直接 {@code end()} / {@code build()}。
 *
 * @param <P> 结束分支后返回的父流程类型（仍是同一个实例）
 */
public interface BranchStage<P> {

    OnStage<P> on(String status);

    BranchStage<P> step(Step<?, ?> step);

    BranchStage<P> decider(FlowDecider decider, String name);

    LoopStage<P> loop(FlowDecider decider);

    LoopStage<P> loop(FlowDecider decider, LoopConfig config);

    ParallelStage<P> parallel();

    ParallelStage<P> parallel(ExecutorService executor, ContextMerger merger);

    BranchStage<P> onFailure(Step<?, ?> errorStep);

    BranchStage<P> onFailureToEnd();

    P endBranch();
}
