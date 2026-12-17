package io.github.aimi.rag.workflow.generation.memory;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatModel;

/**
 * {@link ChatMemory} 的统一构建入口，供各 AbstractGenerationStep 的 Builder 复用。
 *
 * <p>{@link ChatMemoryMode#WINDOW}/{@link ChatMemoryMode#ALL} 使用
 * {@link MessageWindowChatMemory}；{@link ChatMemoryMode#COMPRESSING} 使用
 * {@link CompressingChatMemory}（必须提供摘要模型）。</p>
 */
public final class ChatMemoryFactory {

    /** 窗口记忆的默认最大消息数。 */
    public static final int DEFAULT_MAX_MESSAGES = 20;

    /** 压缩记忆的默认触发阈值。 */
    public static final int DEFAULT_MAX_TOKENS = 8000;

    /** 压缩后默认保留的最近消息条数。 */
    public static final int DEFAULT_KEEP_RECENT_MESSAGES = 10;

    private ChatMemoryFactory() {}

    public static ChatMemory build(ChatMemoryMode mode, int maxMessages,
                                   ChatModel summaryChatModel, int maxTokens,
                                   int keepRecentMessages, String summaryPrompt) {
        return switch (mode) {
            case WINDOW, ALL -> MessageWindowChatMemory.builder()
                    .chatMemoryRepository(new InMemoryChatMemoryRepository())
                    .maxMessages(maxMessages)
                    .build();
            case COMPRESSING -> {
                if (summaryChatModel == null) {
                    throw new IllegalArgumentException("COMPRESSING 模式需要 summaryChatModel(...)");
                }
                yield CompressingChatMemory.builder()
                        .repository(new InMemoryChatMemoryRepository())
                        .chatModel(summaryChatModel)
                        .tokenCountEstimator(TokenCountEstimator.defaultEstimator())
                        .maxTokens(maxTokens)
                        .keepRecentMessages(keepRecentMessages)
                        .summaryPrompt(summaryPrompt)
                        .build();
            }
        };
    }
}
