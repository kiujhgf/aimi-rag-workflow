package io.github.aimi.rag.workflow.generation.flow;

import io.github.aimi.rag.workflow.core.exception.FlowException;
import io.github.aimi.rag.workflow.core.flow.Flow;
import io.github.aimi.rag.workflow.core.flow.FlowExecutionListener;
import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.generation.step.AbstractToolStep;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ToolFlowBuilderTest {

    private static final class FakeTool extends AbstractToolStep {
        FakeTool(String name) {
            super(ToolDefinition.builder()
                    .name(name)
                    .description(name)
                    .inputSchema("{\"type\":\"object\"}")
                    .build());
        }

        @Override
        protected String executeTool(String toolInput, ToolContext toolContext) {
            return getToolDefinition().name() + ":" + toolInput;
        }
    }

    private static final class RecordingListener implements FlowExecutionListener {
        final List<String> steps = new ArrayList<>();

        @Override
        public void onStepStart(String stepName, FlowContext context) {
            steps.add(stepName);
        }
    }

    private static AssistantMessage toolCallsAssistant(AssistantMessage.ToolCall... calls) {
        return new AssistantMessage("", Map.of(), List.of(calls));
    }

    private static AssistantMessage.ToolCall toolCall(String name) {
        return new AssistantMessage.ToolCall("call-" + name, "function", name, "{}");
    }

    private static ChatResponse responseOf(AssistantMessage assistant) {
        ChatResponse response = mock(ChatResponse.class);
        Generation generation = mock(Generation.class);
        when(generation.getOutput()).thenReturn(assistant);
        when(response.getResult()).thenReturn(generation);
        when(response.getResults()).thenReturn(List.of(generation));
        return response;
    }

    private static FlowContext contextWithUserMessage() {
        return FlowContext.create().set("messages", new ArrayList<Message>(List.of(new UserMessage("hi"))));
    }

    @Test
    void shouldBuildSingleToolLoop() {
        ChatModel model = mock(ChatModel.class);
        Flow flow = ToolFlowBuilder.create()
                .start()
                .toolClient(ChatClient.create(model))
                .tools(new FakeTool("get_weather"))
                .end()
                .build();

        assertNotNull(flow);
    }

    @Test
    void shouldRouteSingleToolThenAnswerOverTwoRounds() {
        ChatModel model = mock(ChatModel.class);
        ChatResponse toolCallsResponse = responseOf(toolCallsAssistant(toolCall("get_weather")));
        ChatResponse answerResponse = responseOf(new AssistantMessage("最终答案"));
        when(model.call(any(Prompt.class))).thenReturn(toolCallsResponse, answerResponse);

        Flow flow = ToolFlowBuilder.create()
                .start()
                .toolClient(ChatClient.create(model))
                .tools(new FakeTool("get_weather"))
                .end()
                .build();
        RecordingListener listener = new RecordingListener();
        flow.addListener(listener);

        flow.execute(contextWithUserMessage());

        assertEquals(List.of(
                "START",
                "tool-chat-generation",
                "tool-router",
                "get_weather",
                "tool-router",
                "tool-chat-generation",
                "tool-router"), listener.steps);
    }

    @Test
    void shouldDispatchMultipleToolsSequentially() {
        ChatModel model = mock(ChatModel.class);
        ChatResponse toolCallsResponse =
                responseOf(toolCallsAssistant(toolCall("get_weather"), toolCall("get_time")));
        ChatResponse answerResponse = responseOf(new AssistantMessage("最终答案"));
        when(model.call(any(Prompt.class))).thenReturn(toolCallsResponse, answerResponse);

        Flow flow = ToolFlowBuilder.create()
                .start()
                .toolClient(ChatClient.create(model))
                .tools(new FakeTool("get_weather"), new FakeTool("get_time"))
                .end()
                .build();
        RecordingListener listener = new RecordingListener();
        flow.addListener(listener);

        flow.execute(contextWithUserMessage());

        assertEquals(List.of(
                "START",
                "tool-chat-generation",
                "tool-router",
                "get_weather",
                "tool-router",
                "get_time",
                "tool-router",
                "tool-chat-generation",
                "tool-router"), listener.steps);
    }

    @Test
    void shouldThrowFlowExceptionWhenLoopExceedsLimit() {
        ChatModel model = mock(ChatModel.class);
        ChatResponse toolCallsResponse = responseOf(toolCallsAssistant(toolCall("get_weather")));
        when(model.call(any(Prompt.class))).thenReturn(toolCallsResponse);

        Flow flow = ToolFlowBuilder.create()
                .start()
                .toolClient(ChatClient.create(model))
                .tools(new FakeTool("get_weather"))
                .end()
                .build();

        assertThrows(FlowException.class, () -> flow.execute(contextWithUserMessage()));
    }
}
