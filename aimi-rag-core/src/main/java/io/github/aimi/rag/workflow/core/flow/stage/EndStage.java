package io.github.aimi.rag.workflow.core.flow.stage;

import io.github.aimi.rag.workflow.core.flow.Flow;

/**
 * 结束阶段：以 END 节点收尾并产出可执行流程。
 *
 * @param <S> 自身类型
 */
public interface EndStage<S> {

    S end();

    Flow build();
}
