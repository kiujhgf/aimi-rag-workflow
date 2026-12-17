package io.github.aimi.rag.workflow.core.flow;

import io.github.aimi.rag.workflow.core.flow.stage.StartStage;

/**
 * 默认的流图构建入口：全部阶段由 {@link AbstractFlowBuilder} 提供。
 *
 * <p>{@link #create()} 返回 {@link StartStage}，强制以 {@code start()} 开始，
 * 并只能以 {@code end().build()} 收尾。</p>
 */
public class FlowBuilder extends AbstractFlowBuilder<FlowBuilder> {

    private FlowBuilder() {
    }

    public static StartStage<FlowBuilder> create() {
        return new FlowBuilder();
    }
}
