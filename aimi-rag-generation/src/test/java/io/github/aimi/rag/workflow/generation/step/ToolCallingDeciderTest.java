package io.github.aimi.rag.workflow.generation.step;

import io.github.aimi.rag.workflow.core.model.FlowContext;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ToolCallingDeciderTest {

    private final ToolCallingDecider decider = new ToolCallingDecider();

    private static AssistantMessage.ToolCall toolCall(String name) {
        return new AssistantMessage.ToolCall("call-" + name, "function", name, "{\"k\":\"v\"}");
    }

    @Test
    void shouldReplayResultThenDispatchNextTool() {
        // a 已被上一轮派发，待执行只剩 b
        FlowContext context = FlowContext.create()
                .set("tool_calls", new ArrayList<>(List.of(toolCall("b"))))
                .set("current_tool_call", toolCall("a"))
                .set("tool_result", "结果A")
                .set("messages", new ArrayList<Message>());

        String result = decider.decide(context);

        // 先回灌 a 的结果，再派发 b
        assertEquals("b", result);
        List<Message> messages = context.get("messages");
        assertEquals(1, messages.size());
        assertInstanceOf(ToolResponseMessage.class, messages.get(0));
        ToolResponseMessage.ToolResponse response =
                ((ToolResponseMessage) messages.get(0)).getResponses().get(0);
        assertEquals("a", response.name());
        assertEquals("结果A", response.responseData());
        // 参数已写入 tool_args
        assertEquals("{\"k\":\"v\"}", context.get("tool_args", String.class));
    }

    @Test
    void shouldReturnEndWhenAnswerPresentAndNoToolCalls() {
        FlowContext context = FlowContext.create()
                .set("tool_calls", List.of())
                .set("answer", "最终答案");

        assertEquals(ToolCallingDecider.END, decider.decide(context));
    }

    @Test
    void shouldReturnLoopWhenNoAnswerAndNoToolCalls() {
        FlowContext context = FlowContext.create()
                .set("tool_calls", List.of());

        assertEquals(ToolCallingDecider.LOOP, decider.decide(context));
    }

    @Test
    void shouldDispatchLastToolThenReturnLoopNext() {
        FlowContext context = FlowContext.create()
                .set("tool_calls", new ArrayList<>(List.of(toolCall("only"))));

        // 第一次：派发唯一工具
        assertEquals("only", decider.decide(context));
        assertTrue(((List<?>) context.get("tool_calls")).isEmpty());

        // 模拟工具执行完成，回灌结果
        context.set("tool_result", "结果").set("current_tool_call", toolCall("only"));

        // 第二次：回灌后无 tool_calls 且无 answer → LOOP
        assertEquals(ToolCallingDecider.LOOP, decider.decide(context));
        assertNull(context.get("tool_result"));
    }
}
