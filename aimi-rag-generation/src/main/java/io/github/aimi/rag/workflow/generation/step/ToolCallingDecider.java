package io.github.aimi.rag.workflow.generation.step;

import io.github.aimi.rag.workflow.core.flow.FlowEdge;
import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.core.model.FlowDecider;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;

import java.util.ArrayList;
import java.util.List;

/**
 * 工具循环路由器：在 LLM 节点（{@link ToolChatGenerationStep}）与工具节点
 * （{@code AbstractToolStep}）之间派发，并承担「工具结果回灌为
 * {@link ToolResponseMessage}」的职责。
 *
 * <p>裁决逻辑（按序）：</p>
 * <ol>
 *     <li>若存在上一工具节点的 {@code tool_result}，将其追加为 {@code ToolResponseMessage}
 *     到累积消息列表，并清空结果与当前调用标记；</li>
 *     <li>若仍有待执行 {@code tool_calls}：弹出首个，写入 {@code tool_args} 与当前调用标记，
 *     返回工具名（条件边据此路由到对应工具节点）；</li>
 *     <li>否则：{@code answer} 存在返回 {@value #END}，否则返回 {@value #LOOP}。</li>
 * </ol>
 */
public class ToolCallingDecider implements FlowDecider {

    /** 回到 LLM 节点进行下一轮的路由值（复用 {@link FlowEdge#LOOP} 循环回边语义）。 */
    public static final String LOOP = FlowEdge.LOOP;

    /** 结束流程的路由值。 */
    public static final String END = "end";

    private static final String MESSAGES_KEY = "messages";
    private static final String TOOL_CALLS_KEY = "tool_calls";
    private static final String ANSWER_KEY = "answer";
    private static final String TOOL_ARGS_KEY = "tool_args";
    private static final String TOOL_RESULT_KEY = "tool_result";
    private static final String CURRENT_TOOL_CALL_KEY = "current_tool_call";

    @Override
    public String decide(FlowContext context) {
        replayToolResult(context);

        List<AssistantMessage.ToolCall> toolCalls = context.get(TOOL_CALLS_KEY);
        if (toolCalls != null && !toolCalls.isEmpty()) {
            AssistantMessage.ToolCall call = toolCalls.get(0);
            List<AssistantMessage.ToolCall> remaining =
                    new ArrayList<>(toolCalls.subList(1, toolCalls.size()));
            context.set(TOOL_CALLS_KEY, remaining);
            context.set(TOOL_ARGS_KEY, call.arguments());
            context.set(CURRENT_TOOL_CALL_KEY, call);
            return call.name();
        }

        String answer = context.get(ANSWER_KEY);
        return answer != null ? END : LOOP;
    }

    private void replayToolResult(FlowContext context) {
        String toolResult = context.get(TOOL_RESULT_KEY);
        AssistantMessage.ToolCall currentCall = context.get(CURRENT_TOOL_CALL_KEY);
        if (toolResult == null || currentCall == null) {
            return;
        }

        List<Message> messages = context.get(MESSAGES_KEY);
        List<Message> updated = messages == null ? new ArrayList<>() : new ArrayList<>(messages);
        updated.add(new ToolResponseMessage(List.of(
                new ToolResponseMessage.ToolResponse(currentCall.id(), currentCall.name(), toolResult))));
        context.set(MESSAGES_KEY, updated);
        context.remove(TOOL_RESULT_KEY);
        context.remove(CURRENT_TOOL_CALL_KEY);
    }
}
