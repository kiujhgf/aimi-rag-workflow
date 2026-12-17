package io.github.aimi.rag.workflow.core.flow.stage;

/**
 * 开始阶段：流程的第一个合法动作只能是 {@link #start()}。
 *
 * @param <S> 自身类型，保证链式返回具体 builder
 */
public interface StartStage<S> {

    S start();
}
