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
import org.springframework.ai.chat.model.ChatModel;

import java.util.Collections;
import java.util.Map;

/**
 * Provider-agnostic chat generation step.
 *
 * <p>输入 Map 为 context 全量副本：{@code conversation_id} 读取会话 id（可为空，
 * 空则用构建期 UUID 兜底），prompt 中的 {@code {key}} 占位符也从输入 Map 取值。</p>
 *
 * <p>记忆/历史策略通过 {@link Builder#memoryMode(ChatMemoryMode)} 选择，屏蔽底层
 * advisor 细节：{@link ChatMemoryMode#WINDOW}（仅窗口工作记忆）、
 * {@link ChatMemoryMode#COMPRESSING}（LLM 上下文压缩）、
 * {@link ChatMemoryMode#ALL}（窗口记忆 + 全量历史留痕）。</p>
 *
 * <p>流式输出：通过 builder 配置 {@link Builder#streaming(boolean)} 后，本 Step 不再调用模型，
 * 而是把 {@code stream().content()} 返回的冷 {@code Flux<String>} 作为输出 Map 的
 * {@link #STREAM_KEY} 键返回，由 outputResolver 写回上下文，下游节点自行订阅处理；
 * 该模式下不写默认的 {@code answer}。</p>
 *
 * <p>需要结构化（DTO / JSON schema）输出时，使用 {@link StructuredChatGenerationStep}。</p>
 */
public class ChatGenerationStep extends AbstractChatGenerationStep {

    private static final String STEP_NAME = "chat-generation";

    /** 默认从上下文读取 conversationId 的 key。 */
    public static final String DEFAULT_CONVERSATION_ID_KEY = "conversation_id";

    /** 非流式模式下输出 Map 的 answer key。 */
    public static final String ANSWER_KEY = "answer";

    /** 流式模式下写入上下文的 key。 */
    public static final String STREAM_KEY = "stream";

    private final boolean streaming;
    private final MessageChatMemoryAdvisor memoryAdvisor;
    private final String conversationIdKey;

    private ChatGenerationStep(ChatClient chatClient,
                               String systemPrompt,
                               String userPrompt,
                               boolean streaming,
                               ChatMemory chatMemory,
                               Advisor historyAdvisor,
                               String model,
                               InputResolver inputResolver,
                               OutputResolver outputResolver,
                               String conversationIdKey) {
        super(chatClient, systemPrompt, userPrompt, chatMemory, historyAdvisor, model, inputResolver, outputResolver);
        this.streaming = streaming;
        this.memoryAdvisor = buildMemoryAdvisor();
        this.conversationIdKey = conversationIdKey;
    }

    public static Builder builder(ChatClient chatClient) {
        return new Builder(chatClient);
    }

    public static ConfigurableBuilder builder() {
        return new ConfigurableBuilder();
    }

    @Override
    public String getName() {
        return STEP_NAME;
    }

    @Override
    protected Map<String, Object> doProcess(Map<String, Object> context) throws StepExecuteException {
        String resolvedConversationId = resolveConversationId(context, conversationIdKey);
        String system = applyPlaceholders(systemPrompt, context);
        String user = applyPlaceholders(userPrompt, context);
        if ((system == null || system.isBlank()) && (user == null || user.isBlank())) {
            throw new StepExecuteException(STEP_NAME,
                    "No messages: neither systemPrompt nor userPrompt is configured");
        }

        ChatClient.ChatClientRequestSpec spec = chatClient.prompt()
                .advisors(a -> applyAdvisors(a, resolvedConversationId, context, memoryAdvisor));
        if (system != null && !system.isBlank()) {
            spec = spec.system(system);
        }
        if (user != null && !user.isBlank()) {
            spec = spec.user(user);
        }

        if (!streaming) {
            return Collections.singletonMap(ANSWER_KEY, spec.call().content());
        }

        return Collections.singletonMap(STREAM_KEY, spec.stream().content());
    }

    public static class Builder {
        private final ChatClient chatClient;
        private String systemPrompt;
        private String userPrompt;
        private boolean streaming;
        private ChatMemoryMode memoryMode = ChatMemoryMode.WINDOW;
        private int maxMessages = ChatMemoryFactory.DEFAULT_MAX_MESSAGES;
        private ChatModel summaryChatModel;
        private int maxTokens = ChatMemoryFactory.DEFAULT_MAX_TOKENS;
        private int keepRecentMessages = ChatMemoryFactory.DEFAULT_KEEP_RECENT_MESSAGES;
        private String summaryPrompt;
        private Advisor historyAdvisor;
        private InputResolver inputResolver;
        private OutputResolver outputResolver = DefaultOutputResolver.identity();
        private String conversationIdKey = DEFAULT_CONVERSATION_ID_KEY;

        private Builder(ChatClient chatClient) {
            this.chatClient = chatClient;
        }

        public Builder systemPrompt(String systemPrompt) {
            this.systemPrompt = systemPrompt;
            return this;
        }

        public Builder userPrompt(String userPrompt) {
            this.userPrompt = userPrompt;
            return this;
        }

        /**
         * 开启后把 {@code Flux<String>} 写入上下文 {@link #STREAM_KEY}，由下游节点订阅处理。
         */
        public Builder streaming(boolean streaming) {
            this.streaming = streaming;
            return this;
        }

        public Builder memoryMode(ChatMemoryMode memoryMode) {
            this.memoryMode = memoryMode;
            return this;
        }

        /** 窗口记忆的最大消息数（{@code WINDOW} / {@code ALL} 模式）。 */
        public Builder maxMessages(int maxMessages) {
            this.maxMessages = maxMessages;
            return this;
        }

        /** 压缩记忆的摘要模型（{@code COMPRESSING} 模式必填）。 */
        public Builder summaryChatModel(ChatModel summaryChatModel) {
            this.summaryChatModel = summaryChatModel;
            return this;
        }

        /** 压缩记忆触发阈值（{@code COMPRESSING} 模式）。 */
        public Builder maxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
            return this;
        }

        /** 压缩后保留的最近消息条数（{@code COMPRESSING} 模式）。 */
        public Builder keepRecentMessages(int keepRecentMessages) {
            this.keepRecentMessages = keepRecentMessages;
            return this;
        }

        /** 压缩摘要提示词模板（{@code COMPRESSING} 模式，可选）。 */
        public Builder summaryPrompt(String summaryPrompt) {
            this.summaryPrompt = summaryPrompt;
            return this;
        }

        /** 全量历史留痕的 advisor，直接挂载到请求链（可选）。 */
        public Builder historyAdvisor(Advisor historyAdvisor) {
            this.historyAdvisor = historyAdvisor;
            return this;
        }

        public Builder inputResolver(InputResolver inputResolver) {
            this.inputResolver = inputResolver;
            return this;
        }

        public Builder outputResolver(OutputResolver outputResolver) {
            this.outputResolver = outputResolver;
            return this;
        }

        /** 设置从上下文读取会话 id 的 key（默认 {@link #DEFAULT_CONVERSATION_ID_KEY}）。 */
        public Builder conversationIdKey(String conversationIdKey) {
            this.conversationIdKey = conversationIdKey;
            return this;
        }

        public ChatGenerationStep build() {
            ChatMemory chatMemory = ChatMemoryFactory.build(memoryMode, maxMessages,
                    summaryChatModel, maxTokens, keepRecentMessages, summaryPrompt);
            InputResolver resolved = inputResolver != null
                    ? inputResolver
                    : newPromptInputResolver(systemPrompt, userPrompt, conversationIdKey);
            return new ChatGenerationStep(chatClient, systemPrompt, userPrompt, streaming,
                    chatMemory, historyAdvisor, null, resolved, outputResolver, conversationIdKey);
        }
    }

    public static class ConfigurableBuilder {
        private String apiKey;
        private String baseUrl;
        private String model = "gpt-4o-mini";
        private String systemPrompt;
        private String userPrompt;
        private boolean streaming;
        private ChatMemoryMode memoryMode = ChatMemoryMode.WINDOW;
        private int maxMessages = ChatMemoryFactory.DEFAULT_MAX_MESSAGES;
        private ChatModel summaryChatModel;
        private int maxTokens = ChatMemoryFactory.DEFAULT_MAX_TOKENS;
        private int keepRecentMessages = ChatMemoryFactory.DEFAULT_KEEP_RECENT_MESSAGES;
        private String summaryPrompt;
        private Advisor historyAdvisor;
        private InputResolver inputResolver;
        private OutputResolver outputResolver = DefaultOutputResolver.identity();
        private String conversationIdKey = DEFAULT_CONVERSATION_ID_KEY;

        private ConfigurableBuilder() {}

        public ConfigurableBuilder apiKey(String apiKey) {
            this.apiKey = apiKey;
            return this;
        }

        public ConfigurableBuilder baseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
            return this;
        }

        public ConfigurableBuilder model(String model) {
            this.model = model;
            return this;
        }

        public ConfigurableBuilder systemPrompt(String systemPrompt) {
            this.systemPrompt = systemPrompt;
            return this;
        }

        public ConfigurableBuilder userPrompt(String userPrompt) {
            this.userPrompt = userPrompt;
            return this;
        }

        public ConfigurableBuilder streaming(boolean streaming) {
            this.streaming = streaming;
            return this;
        }

        public ConfigurableBuilder memoryMode(ChatMemoryMode memoryMode) {
            this.memoryMode = memoryMode;
            return this;
        }

        public ConfigurableBuilder maxMessages(int maxMessages) {
            this.maxMessages = maxMessages;
            return this;
        }

        public ConfigurableBuilder summaryChatModel(ChatModel summaryChatModel) {
            this.summaryChatModel = summaryChatModel;
            return this;
        }

        public ConfigurableBuilder maxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
            return this;
        }

        public ConfigurableBuilder keepRecentMessages(int keepRecentMessages) {
            this.keepRecentMessages = keepRecentMessages;
            return this;
        }

        public ConfigurableBuilder summaryPrompt(String summaryPrompt) {
            this.summaryPrompt = summaryPrompt;
            return this;
        }

        public ConfigurableBuilder historyAdvisor(Advisor historyAdvisor) {
            this.historyAdvisor = historyAdvisor;
            return this;
        }

        public ConfigurableBuilder inputResolver(InputResolver inputResolver) {
            this.inputResolver = inputResolver;
            return this;
        }

        public ConfigurableBuilder outputResolver(OutputResolver outputResolver) {
            this.outputResolver = outputResolver;
            return this;
        }

        /** 设置从上下文读取会话 id 的 key（默认 {@link #DEFAULT_CONVERSATION_ID_KEY}）。 */
        public ConfigurableBuilder conversationIdKey(String conversationIdKey) {
            this.conversationIdKey = conversationIdKey;
            return this;
        }

        public ChatGenerationStep build() {
            ChatModel chatModel = createOpenAiChatModel(apiKey, baseUrl, model);

            ChatModel effectiveSummary = (memoryMode == ChatMemoryMode.COMPRESSING && summaryChatModel == null)
                    ? chatModel
                    : summaryChatModel;
            ChatMemory chatMemory = ChatMemoryFactory.build(memoryMode, maxMessages,
                    effectiveSummary, maxTokens, keepRecentMessages, summaryPrompt);

            InputResolver resolved = inputResolver != null
                    ? inputResolver
                    : newPromptInputResolver(systemPrompt, userPrompt, conversationIdKey);
            return new ChatGenerationStep(ChatClient.create(chatModel), systemPrompt, userPrompt, streaming,
                    chatMemory, historyAdvisor, model, resolved, outputResolver, conversationIdKey);
        }
    }
}
