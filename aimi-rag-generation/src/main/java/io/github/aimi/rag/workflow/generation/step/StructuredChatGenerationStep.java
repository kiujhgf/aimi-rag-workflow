package io.github.aimi.rag.workflow.generation.step;

import io.github.aimi.rag.workflow.core.exception.StepExecuteException;
import io.github.aimi.rag.workflow.core.resolver.DefaultOutputResolver;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.generation.memory.ChatMemoryFactory;
import io.github.aimi.rag.workflow.generation.memory.ChatMemoryMode;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.converter.StructuredOutputConverter;
import org.springframework.core.ParameterizedTypeReference;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 支持结构化输出的聊天生成步骤，通过 {@link ChatClient#prompt()} 的 {@code entity()}
 * 把模型输出转换为指定类型（默认使用 {@link BeanOutputConverter}），
 * JSON schema 格式指令由 ChatClient 自动追加到用户消息。
 *
 * <p>消息组装规则与 {@link ChatGenerationStep} 一致：{@code messages} 非空时透传，
 * 否则由 systemPrompt / userPrompt 组装（支持 {@code {key}} 占位符）。</p>
 *
 * <p>记忆/历史策略与 {@link ChatGenerationStep} 对齐，通过
 * {@link Builder#memoryMode(ChatMemoryMode)} 选择：{@link ChatMemoryMode#WINDOW}（窗口工作记忆）、
 * {@link ChatMemoryMode#COMPRESSING}（LLM 上下文压缩）、{@link ChatMemoryMode#ALL}（窗口记忆 + 全量历史留痕）。
 * 会话 id 从上下文 {@code conversation_id} 读取（缺失时用构建期 UUID 兜底）。</p>
 *
 * <p>转换结果写入上下文，默认 key 为 {@code structured}。
 * 转换失败抛 {@link StepExecuteException}。</p>
 *
 * <p>流式输出：该 Step 内部始终使用 {@code stream()} 调用模型，等待全部分片返回后
 * 再交给 converter 转换。由于 {@code StreamResponseSpec} 没有 {@code entity()} 重载，
 * 格式指令由本类手动追加到最后一条用户消息。</p>
 *
 * <p>用法：</p>
 * <pre>{@code
 * StructuredChatGenerationStep<Person> step =
 *         StructuredChatGenerationStep.builder(chatClient, Person.class).build();
 *
 * StructuredChatGenerationStep<List<Person>> listStep =
 *         StructuredChatGenerationStep.builder(chatClient, new ParameterizedTypeReference<List<Person>>() {})
 *                 .userPrompt("列出 {count} 个人物")
 *                 .build();
 * }</pre>
 *
 * @param <T> 结构化输出类型
 */
public class StructuredChatGenerationStep<T> extends AbstractChatGenerationStep {

    private static final String STEP_NAME = "structured-chat-generation";

    private static final String DEFAULT_CONVERSATION_ID_KEY = "conversation_id";

    /** 输入 Map 中消息列表的 key。 */
    public static final String MESSAGES_KEY = "messages";

    /** 输出 Map 中结构化结果的 key。 */
    public static final String STRUCTURED_KEY = "structured";

    private final StructuredOutputConverter<T> outputConverter;
    private final MessageChatMemoryAdvisor memoryAdvisor;

    private StructuredChatGenerationStep(ChatClient chatClient,
                                         StructuredOutputConverter<T> outputConverter,
                                         String systemPrompt,
                                         String userPrompt,
                                         ChatMemory chatMemory,
                                         Advisor historyAdvisor,
                                         String model,
                                         InputResolver inputResolver,
                                         OutputResolver outputResolver) {
        super(chatClient, systemPrompt, userPrompt, chatMemory, historyAdvisor, model, inputResolver, outputResolver);
        this.outputConverter = outputConverter;
        this.memoryAdvisor = buildMemoryAdvisor();
    }

    public static <T> Builder<T> builder(ChatClient chatClient, Class<T> outputType) {
        return new Builder<>(chatClient, new BeanOutputConverter<>(outputType));
    }

    public static <T> Builder<T> builder(ChatClient chatClient, ParameterizedTypeReference<T> outputType) {
        return new Builder<>(chatClient, new BeanOutputConverter<>(outputType));
    }

    public static <T> Builder<T> builder(ChatClient chatClient, StructuredOutputConverter<T> outputConverter) {
        return new Builder<>(chatClient, outputConverter);
    }

    public static <T> ConfigurableBuilder<T> builder(Class<T> outputType) {
        return new ConfigurableBuilder<>(new BeanOutputConverter<>(outputType));
    }

    public static <T> ConfigurableBuilder<T> builder(ParameterizedTypeReference<T> outputType) {
        return new ConfigurableBuilder<>(new BeanOutputConverter<>(outputType));
    }

    @Override
    public String getName() {
        return STEP_NAME;
    }

    @Override
    @SuppressWarnings("unchecked")
    protected Map<String, Object> doProcess(Map<String, Object> context) throws StepExecuteException {
        List<Message> input = (List<Message>) context.get(MESSAGES_KEY);
        List<Message> messages = resolveMessages(input, context);
        String conversationId = resolveConversationId(context, DEFAULT_CONVERSATION_ID_KEY);
        try {
            List<Message> streamingMessages = appendFormatInstructions(messages, outputConverter.getFormat());
            StringBuilder raw = new StringBuilder();
            chatClient.prompt().messages(streamingMessages)
                    .advisors(a -> applyAdvisors(a, conversationId, context, memoryAdvisor))
                    .stream().content()
                    .doOnNext(raw::append)
                    .blockLast();
            return Collections.singletonMap(STRUCTURED_KEY, outputConverter.convert(raw.toString()));
        } catch (RuntimeException e) {
            throw new StepExecuteException(STEP_NAME, "Failed to generate structured output", e);
        }
    }

    /**
     * 流式模式下 {@code StreamResponseSpec} 没有 {@code entity()} 重载，无法自动注入格式指令，
     * 因此按与 ChatClient 一致的规则追加到最后一条用户消息末尾。
     */
    private static List<Message> appendFormatInstructions(List<Message> messages, String format) {
        if (format == null || format.isBlank()) {
            return messages;
        }

        List<Message> augmented = new ArrayList<>(messages);
        for (int i = augmented.size() - 1; i >= 0; i--) {
            if (augmented.get(i) instanceof UserMessage userMessage) {
                String text = userMessage.getText();
                String augmentedText = (text == null || text.isEmpty())
                        ? format
                        : text + System.lineSeparator() + format;
                augmented.set(i, userMessage.mutate().text(augmentedText).build());
                return augmented;
            }
        }
        augmented.add(new UserMessage(format));
        return augmented;
    }

    public StructuredOutputConverter<T> getOutputConverter() {
        return outputConverter;
    }

    public static class Builder<T> {
        private final ChatClient chatClient;
        private final StructuredOutputConverter<T> outputConverter;
        private String systemPrompt;
        private String userPrompt;
        private ChatMemoryMode memoryMode = ChatMemoryMode.WINDOW;
        private int maxMessages = ChatMemoryFactory.DEFAULT_MAX_MESSAGES;
        private ChatModel summaryChatModel;
        private int maxTokens = ChatMemoryFactory.DEFAULT_MAX_TOKENS;
        private int keepRecentMessages = ChatMemoryFactory.DEFAULT_KEEP_RECENT_MESSAGES;
        private String summaryPrompt;
        private Advisor historyAdvisor;
        private InputResolver inputResolver;
        private OutputResolver outputResolver = DefaultOutputResolver.identity();

        private Builder(ChatClient chatClient, StructuredOutputConverter<T> outputConverter) {
            this.chatClient = chatClient;
            this.outputConverter = outputConverter;
        }

        public Builder<T> systemPrompt(String systemPrompt) {
            this.systemPrompt = systemPrompt;
            return this;
        }

        public Builder<T> userPrompt(String userPrompt) {
            this.userPrompt = userPrompt;
            return this;
        }

        public Builder<T> memoryMode(ChatMemoryMode memoryMode) {
            this.memoryMode = memoryMode;
            return this;
        }

        public Builder<T> maxMessages(int maxMessages) {
            this.maxMessages = maxMessages;
            return this;
        }

        public Builder<T> summaryChatModel(ChatModel summaryChatModel) {
            this.summaryChatModel = summaryChatModel;
            return this;
        }

        public Builder<T> maxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
            return this;
        }

        public Builder<T> keepRecentMessages(int keepRecentMessages) {
            this.keepRecentMessages = keepRecentMessages;
            return this;
        }

        public Builder<T> summaryPrompt(String summaryPrompt) {
            this.summaryPrompt = summaryPrompt;
            return this;
        }

        public Builder<T> historyAdvisor(Advisor historyAdvisor) {
            this.historyAdvisor = historyAdvisor;
            return this;
        }

        public Builder<T> inputResolver(InputResolver inputResolver) {
            this.inputResolver = inputResolver;
            return this;
        }

        public Builder<T> outputResolver(OutputResolver outputResolver) {
            this.outputResolver = outputResolver;
            return this;
        }

        public StructuredChatGenerationStep<T> build() {
            ChatMemory chatMemory = ChatMemoryFactory.build(memoryMode, maxMessages,
                    summaryChatModel, maxTokens, keepRecentMessages, summaryPrompt);
            InputResolver resolved = inputResolver != null
                    ? inputResolver
                    : newPromptInputResolver(systemPrompt, userPrompt, DEFAULT_CONVERSATION_ID_KEY, MESSAGES_KEY);
            return new StructuredChatGenerationStep<>(chatClient, outputConverter, systemPrompt, userPrompt,
                    chatMemory, historyAdvisor, null, resolved, outputResolver);
        }
    }

    public static class ConfigurableBuilder<T> {
        private final StructuredOutputConverter<T> outputConverter;
        private String apiKey;
        private String baseUrl;
        private String model = "gpt-4o-mini";
        private String systemPrompt;
        private String userPrompt;
        private ChatMemoryMode memoryMode = ChatMemoryMode.WINDOW;
        private int maxMessages = ChatMemoryFactory.DEFAULT_MAX_MESSAGES;
        private ChatModel summaryChatModel;
        private int maxTokens = ChatMemoryFactory.DEFAULT_MAX_TOKENS;
        private int keepRecentMessages = ChatMemoryFactory.DEFAULT_KEEP_RECENT_MESSAGES;
        private String summaryPrompt;
        private Advisor historyAdvisor;
        private InputResolver inputResolver;
        private OutputResolver outputResolver = DefaultOutputResolver.identity();

        private ConfigurableBuilder(StructuredOutputConverter<T> outputConverter) {
            this.outputConverter = outputConverter;
        }

        public ConfigurableBuilder<T> apiKey(String apiKey) {
            this.apiKey = apiKey;
            return this;
        }

        public ConfigurableBuilder<T> baseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
            return this;
        }

        public ConfigurableBuilder<T> model(String model) {
            this.model = model;
            return this;
        }

        public ConfigurableBuilder<T> systemPrompt(String systemPrompt) {
            this.systemPrompt = systemPrompt;
            return this;
        }

        public ConfigurableBuilder<T> userPrompt(String userPrompt) {
            this.userPrompt = userPrompt;
            return this;
        }

        public ConfigurableBuilder<T> memoryMode(ChatMemoryMode memoryMode) {
            this.memoryMode = memoryMode;
            return this;
        }

        public ConfigurableBuilder<T> maxMessages(int maxMessages) {
            this.maxMessages = maxMessages;
            return this;
        }

        public ConfigurableBuilder<T> summaryChatModel(ChatModel summaryChatModel) {
            this.summaryChatModel = summaryChatModel;
            return this;
        }

        public ConfigurableBuilder<T> maxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
            return this;
        }

        public ConfigurableBuilder<T> keepRecentMessages(int keepRecentMessages) {
            this.keepRecentMessages = keepRecentMessages;
            return this;
        }

        public ConfigurableBuilder<T> summaryPrompt(String summaryPrompt) {
            this.summaryPrompt = summaryPrompt;
            return this;
        }

        public ConfigurableBuilder<T> historyAdvisor(Advisor historyAdvisor) {
            this.historyAdvisor = historyAdvisor;
            return this;
        }

        public ConfigurableBuilder<T> inputResolver(InputResolver inputResolver) {
            this.inputResolver = inputResolver;
            return this;
        }

        public ConfigurableBuilder<T> outputResolver(OutputResolver outputResolver) {
            this.outputResolver = outputResolver;
            return this;
        }

        public StructuredChatGenerationStep<T> build() {
            ChatModel chatModel = createOpenAiChatModel(apiKey, baseUrl, model);

            ChatModel effectiveSummary = (memoryMode == ChatMemoryMode.COMPRESSING && summaryChatModel == null)
                    ? chatModel
                    : summaryChatModel;
            ChatMemory chatMemory = ChatMemoryFactory.build(memoryMode, maxMessages,
                    effectiveSummary, maxTokens, keepRecentMessages, summaryPrompt);

            InputResolver resolved = inputResolver != null
                    ? inputResolver
                    : newPromptInputResolver(systemPrompt, userPrompt, DEFAULT_CONVERSATION_ID_KEY, MESSAGES_KEY);
            return new StructuredChatGenerationStep<>(ChatClient.create(chatModel), outputConverter,
                    systemPrompt, userPrompt, chatMemory, historyAdvisor, model, resolved, outputResolver);
        }
    }
}
