package io.github.aimi.rag.workflow.generation.flow;

import io.github.aimi.rag.workflow.core.flow.AbstractFlowBuilder;
import io.github.aimi.rag.workflow.core.flow.FlowEdge;
import io.github.aimi.rag.workflow.core.flow.FlowNode;
import io.github.aimi.rag.workflow.core.flow.stage.StartStage;
import io.github.aimi.rag.workflow.generation.step.AbstractToolStep;
import io.github.aimi.rag.workflow.generation.step.ToolCallingDecider;
import io.github.aimi.rag.workflow.generation.step.ToolChatGenerationStep;
import org.springframework.ai.chat.client.ChatClient;

import java.util.Arrays;
import java.util.List;

/**
 * 工具调用流构建器：把「模型 → 工具路由 → 工具 → 回模型」循环封装为
 * {@code toolClient(chatClient).tools(tool...)} 一句话语法糖。
 *
 * <p>装配后的图结构：</p>
 * <pre>
 * start → ToolChatGenerationStep → ToolCallingDecider ─┬─(工具名A)─► ToolStep A ─┐
 *                                                      ├─(工具名B)─► ToolStep B ─┤
 *                                                      ├─("LOOP")────────────────┴─► 回 gen
 *                                                      └─("end")─► END
 * </pre>
 */
public class ToolFlowBuilder extends AbstractFlowBuilder<ToolFlowBuilder>
        implements ToolClientStage<ToolFlowBuilder>, ToolSelectorStage<ToolFlowBuilder> {

    private ToolChatGenerationStep genStep;
    private FlowNode genNode;
    private FlowNode decNode;

    private ToolFlowBuilder() {
    }

    public static StartStage<ToolFlowBuilder> create() {
        return new ToolFlowBuilder();
    }

    @Override
    public ToolSelectorStage<ToolFlowBuilder> toolClient(ChatClient chatClient) {
        genStep = ToolChatGenerationStep.builder(chatClient).build();
        step(genStep);
        genNode = lastNode();
        decider(new ToolCallingDecider(), "tool-router");
        decNode = currentBranchDecider();
        return this;
    }

    @Override
    public ToolSelectorStage<ToolFlowBuilder> tool(AbstractToolStep tool) {
        FlowNode toolNode = addStepNode(tool);
        link(decNode, toolNode, new FlowEdge(tool.getName()));
        link(toolNode, decNode, new FlowEdge(FlowEdge.LOOP));
        genStep.addToolCallback(tool);
        return this;
    }

    @Override
    public ToolFlowBuilder tools(AbstractToolStep... tools) {
        return tools(Arrays.asList(tools));
    }

    @Override
    public ToolFlowBuilder tools(List<AbstractToolStep> tools) {
        for (AbstractToolStep tool : tools) {
            tool(tool);
        }
        link(decNode, genNode, new FlowEdge(FlowEdge.LOOP));
        link(decNode, endNode(), new FlowEdge(ToolCallingDecider.END));
        endBranch();
        return this;
    }
}
