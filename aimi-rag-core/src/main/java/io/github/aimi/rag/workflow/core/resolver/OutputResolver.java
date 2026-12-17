package io.github.aimi.rag.workflow.core.resolver;

import io.github.aimi.rag.workflow.core.model.FlowContext;

import java.util.Map;

/**
 * 输出解析器：把 {@code doProcess} 返回的 Map 写回 context。
 *
 * <p>与 {@link InputResolver} 的对称点在于「Map 进」；写回阶段需要目标，故额外接收
 * {@link FlowContext}，由 resolver 自行决定写回哪些 key（null 值不写回）。</p>
 */
@FunctionalInterface
public interface OutputResolver {

    void resolve(Map<String, Object> outputs, FlowContext context);
}
