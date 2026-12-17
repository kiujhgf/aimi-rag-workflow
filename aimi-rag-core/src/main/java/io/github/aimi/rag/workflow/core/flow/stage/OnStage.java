package io.github.aimi.rag.workflow.core.flow.stage;

import io.github.aimi.rag.workflow.core.step.Step;

/**
 * 状态路由阶段：{@code on(status)} 之后必须用 {@link #to(Step)} 指定该状态的落点。
 *
 * @param <P> 结束分支后返回的父流程类型
 */
public interface OnStage<P> {

    BranchStage<P> to(Step<?, ?> step);
}
