package io.github.aimi.rag.workflow.generation.flow;

import org.springframework.ai.chat.client.ChatClient;

/**
 * 工具调用入口阶段：{@code toolClient(chatClient)} 之后进入 {@link ToolSelectorStage}。
 *
 * @param <P> 父流程类型
 */
public interface ToolClientStage<P> {

    ToolSelectorStage<P> toolClient(ChatClient chatClient);
}
