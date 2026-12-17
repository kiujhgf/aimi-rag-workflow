package io.github.aimi.rag.workflow.generation.step;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;

import java.util.List;

/**
 * {@link ToolChatGenerationStep} 单轮调用的返回载体：既保留模型原始响应，也承载供
 * 图内工具循环编排使用的累积消息与待执行调用。
 *
 * @param chatResponse 模型原始响应（内部工具循环已关闭，可能含 tool_calls）
 * @param messages     累积消息（含本轮追加的 assistant 消息）
 * @param toolCalls    待执行的工具调用；无调用时为空列表
 * @param answer       最终文本；本轮仍需调用工具时为 null
 */
public record ToolGenerationResult(
        ChatResponse chatResponse,
        List<Message> messages,
        List<AssistantMessage.ToolCall> toolCalls,
        String answer) {
}
