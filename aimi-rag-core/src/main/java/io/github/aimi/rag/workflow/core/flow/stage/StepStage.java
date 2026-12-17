package io.github.aimi.rag.workflow.core.flow.stage;

import io.github.aimi.rag.workflow.core.flow.ContextMerger;
import io.github.aimi.rag.workflow.core.flow.LoopConfig;
import io.github.aimi.rag.workflow.core.model.FlowDecider;
import io.github.aimi.rag.workflow.core.step.Step;

import java.util.concurrent.ExecutorService;

/**
 * 主线阶段：追加步骤、开启分支/循环/并发，或挂错误路由。
 *
 * @param <P> 实现类的具体类型（阶段视图只是收窄静态类型，实例不变）
 */
public interface StepStage<P> {

    P step(Step<?, ?> step);

    BranchStage<P> decider(FlowDecider decider, String name);

    LoopStage<P> loop(FlowDecider decider);

    LoopStage<P> loop(FlowDecider decider, LoopConfig config);

    ParallelStage<P> parallel();

    ParallelStage<P> parallel(ExecutorService executor);

    ParallelStage<P> parallel(ExecutorService executor, ContextMerger merger);

    P onFailure(Step<?, ?> errorStep);

    P onFailureToEnd();
}
