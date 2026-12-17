package io.github.aimi.rag.workflow.generation.flow;

import io.github.aimi.rag.workflow.generation.step.AbstractToolStep;

import java.util.List;

/**
 * 工具选择阶段：声明一个或多个工具并闭合工具循环，返回父流程阶段。
 *
 * @param <P> 父流程类型
 */
public interface ToolSelectorStage<P> {

    ToolSelectorStage<P> tool(AbstractToolStep tool);

    P tools(AbstractToolStep... tools);

    P tools(List<AbstractToolStep> tools);
}
