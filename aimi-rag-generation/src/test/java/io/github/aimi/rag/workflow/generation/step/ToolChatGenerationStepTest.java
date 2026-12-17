package io.github.aimi.rag.workflow.generation.step;

import io.github.aimi.rag.workflow.core.model.FlowContext;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ToolChatGenerationStepTest {

    private static AssistantMessage assistantWithToolCalls() {
        return new AssistantMessage("", Map.of(), List.of(
                new AssistantMessage.ToolCall("call-1", "function", "get_weather", "{\"city\":\"北京\"}"),
                new AssistantMessage.ToolCall("call-2", "function", "get_time", "{}")));
    }

    private static ChatModel mockModelReturning(AssistantMessage assistant) {
        ChatModel chatModel = mock(ChatModel.class);
        ChatResponse response = mock(ChatResponse.class);
        Generation generation = mock(Generation.class);
        when(generation.getOutput()).thenReturn(assistant);
        when(response.getResult()).thenReturn(generation);
        when(response.getResults()).thenReturn(List.of(generation));
        when(chatModel.call(any(Prompt.class))).thenReturn(response);
        return chatModel;
    }

    @Test
    void shouldWriteToolCallsWithoutAnswer() throws Exception {
        ChatModel chatModel = mockModelReturning(assistantWithToolCalls());
        ToolChatGenerationStep step = ToolChatGenerationStep.builder(ChatClient.create(chatModel))
                .userPrompt("{question}")
                .build();

        FlowContext context = FlowContext.create()
                .set("conversation_id", "conv-1")
                .set("question", "北京天气");

        step.process(context);

        assertNull(context.get("answer"));
        List<AssistantMessage.ToolCall> toolCalls = context.get("tool_calls");
        assertEquals(2, toolCalls.size());
        assertEquals("get_weather", toolCalls.get(0).name());
        assertEquals("{\"city\":\"北京\"}", toolCalls.get(0).arguments());
    }

    @Test
    void shouldWriteAnswerAndEmptyToolCalls() throws Exception {
        ChatModel chatModel = mockModelReturning(new AssistantMessage("最终答案"));
        ToolChatGenerationStep step = ToolChatGenerationStep.builder(ChatClient.create(chatModel))
                .userPrompt("你好")
                .build();

        FlowContext context = FlowContext.create().set("conversation_id", "conv-1");
        step.process(context);

        assertEquals("最终答案", context.get("answer", String.class));
        List<AssistantMessage.ToolCall> toolCalls = context.get("tool_calls");
        assertTrue(toolCalls.isEmpty());
    }

    @Test
    void shouldAccumulateMessages() throws Exception {
        ChatModel chatModel = mockModelReturning(assistantWithToolCalls());
        ToolChatGenerationStep step = ToolChatGenerationStep.builder(ChatClient.create(chatModel))
                .userPrompt("你好")
                .build();

        FlowContext context = FlowContext.create().set("conversation_id", "conv-1");
        step.process(context);

        List<?> messages = context.get("messages");
        assertNotNull(messages);
        assertEquals(2, messages.size()); // UserMessage + AssistantMessage
        assertInstanceOf(AssistantMessage.class, messages.get(1));
    }

    @Test
    void shouldPassSystemPromptViaSystemMethod() throws Exception {
        ChatModel chatModel = mockModelReturning(new AssistantMessage("ok"));
        ToolChatGenerationStep step = ToolChatGenerationStep.builder(ChatClient.create(chatModel))
                .systemPrompt("你是助手")
                .userPrompt("你好")
                .build();

        FlowContext context = FlowContext.create().set("conversation_id", "conv-1");
        step.process(context);

        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(captor.capture());
        List<Message> instructions = captor.getValue().getInstructions();
        assertEquals(2, instructions.size());
        assertInstanceOf(SystemMessage.class, instructions.get(0));
        assertEquals("你是助手", instructions.get(0).getText());
        assertInstanceOf(UserMessage.class, instructions.get(1));
        assertEquals("你好", instructions.get(1).getText());
    }

    @Test
    void shouldWriteMemoryOnFinalAnswer() throws Exception {
        ChatModel chatModel = mockModelReturning(new AssistantMessage("最终答案"));
        ToolChatGenerationStep step = ToolChatGenerationStep.builder(ChatClient.create(chatModel))
                .userPrompt("你好")
                .build();

        FlowContext context = FlowContext.create().set("conversation_id", "conv-1");
        step.process(context);

        List<Message> memory = step.getChatMemory().get("conv-1");
        assertEquals(2, memory.size());
        assertInstanceOf(UserMessage.class, memory.get(0));
        assertEquals("你好", memory.get(0).getText());
        assertInstanceOf(AssistantMessage.class, memory.get(1));
        assertEquals("最终答案", memory.get(1).getText());
    }

    @Test
    void shouldNotWriteMemoryWhileToolCallsPending() throws Exception {
        ChatModel chatModel = mockModelReturning(assistantWithToolCalls());
        ToolChatGenerationStep step = ToolChatGenerationStep.builder(ChatClient.create(chatModel))
                .userPrompt("北京天气")
                .build();

        FlowContext context = FlowContext.create().set("conversation_id", "conv-1");
        step.process(context);

        assertTrue(step.getChatMemory().get("conv-1").isEmpty());
    }

    @Test
    void shouldExposeMetadata() {
        ToolChatGenerationStep step = ToolChatGenerationStep.builder(ChatClient.create(mock(ChatModel.class)))
                .userPrompt("你好")
                .build();

        assertEquals("tool-chat-generation", step.getName());
        assertEquals(io.github.aimi.rag.workflow.core.model.StepType.GENERATION, step.getType());
    }

    @Test
    void shouldRegisterToolCallbackAfterConstruction() {
        ToolChatGenerationStep step = ToolChatGenerationStep.builder(ChatClient.create(mock(ChatModel.class)))
                .userPrompt("你好")
                .build();
        ToolCallback tool = mock(ToolCallback.class);

        step.addToolCallback(tool);

        assertEquals(1, step.getToolCallbacks().size());
        assertTrue(step.getToolCallbacks().contains(tool));
    }

    @Test
    void shouldCombineInitialAndAddedToolCallbacks() {
        ToolCallback initial = mock(ToolCallback.class);
        ToolChatGenerationStep step = ToolChatGenerationStep.builder(ChatClient.create(mock(ChatModel.class)))
                .userPrompt("你好")
                .toolCallbacks(initial)
                .build();
        ToolCallback added = mock(ToolCallback.class);

        step.addToolCallback(added);

        assertEquals(2, step.getToolCallbacks().size());
        assertTrue(step.getToolCallbacks().contains(initial));
        assertTrue(step.getToolCallbacks().contains(added));
    }
}
