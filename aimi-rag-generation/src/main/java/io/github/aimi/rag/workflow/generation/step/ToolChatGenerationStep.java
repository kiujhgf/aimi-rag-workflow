package io.github.aimi.rag.workflow.generation.step;

import io.github.aimi.rag.workflow.core.exception.StepExecuteException;
import io.github.aimi.rag.workflow.core.resolver.DefaultOutputResolver;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.generation.memory.ChatMemoryFactory;
import io.github.aimi.rag.workflow.generation.memory.ChatMemoryMode;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 支持工具调用的生成步骤：保持 {@link ChatGenerationStep} 的 prompt / 记忆 / 历史能力，
 * 同时关闭 ChatModel 内部工具执行循环，把模型返回的原始 {@link ChatResponse} 与待执行
 * {@code tool_calls} 交给图内工具节点（{@code AbstractToolStep}）执行。
 *
 * <p>单轮语义：一次 {@code doProcess} 只做一次模型调用。工具循环由 Flow 的 decider
 * 条件边 + LOOP 回边驱动，本 Step 不自行循环。</p>
 *
 * <p>工作记忆（{@link ChatMemory}）在「逻辑 turn 边界」手动读写，而不是每轮挂载
 * {@code MessageChatMemoryAdvisor}——后者在工具循环的多轮调用中会重复写入 user 消息：</p>
 * <ul>
 *     <li>首轮：从 {@link ChatMemory} 读取历史，prepend 到本轮消息；</li>
 *     <li>中间轮：消息在上下文 {@link #MESSAGES_KEY} 中累积，不读写记忆；</li>
 *     <li>最终轮（模型给出普通文本）：把本轮 {@code [user, assistant]} 写入 {@link ChatMemory}。</li>
 * </ul>
 *
 * <p>全量历史留痕通过 {@link ChatHistoryRecordingAdvisor}（{@code historyAdvisor}）保留；
 * 在工具循环的多轮调用下，该 advisor 会按轮记录多条 turn（中间轮 assistant 为 tool_calls 时
 * 文本可能为空），工具消息的精确落库属于 TD-005 后续范围。</p>
 */
public class ToolChatGenerationStep extends AbstractChatGenerationStep {

    private static final String STEP_NAME = "tool-chat-generation";

    public static final String DEFAULT_CONVERSATION_ID_KEY = "conversation_id";

    /** 累积消息写入上下文的 key。 */
    public static final String MESSAGES_KEY = "messages";

    /** 待执行工具调用写入上下文的 key。 */
    public static final String TOOL_CALLS_KEY = "tool_calls";

    /** 最终文本写入上下文的 key。 */
    public static final String ANSWER_KEY = "answer";

    private final CopyOnWriteArrayList<ToolCallback> toolCallbacks;

    private ToolChatGenerationStep(ChatClient chatClient,
                                   String systemPrompt,
                                   String userPrompt,
                                   List<ToolCallback> toolCallbacks,
                                   ChatMemory chatMemory,
                                   Advisor historyAdvisor,
                                   String model,
                                   InputResolver inputResolver,
                                   OutputResolver outputResolver) {
        super(chatClient, systemPrompt, userPrompt, chatMemory, historyAdvisor, model, inputResolver, outputResolver);
        this.toolCallbacks = new CopyOnWriteArrayList<>();
        if (toolCallbacks != null) {
            this.toolCallbacks.addAll(toolCallbacks);
        }
    }

    public static Builder builder(ChatClient chatClient) {
        return new Builder(chatClient);
    }

    @Override
    public String getName() {
        return STEP_NAME;
    }

    @Override
    @SuppressWarnings("unchecked")
    protected Map<String, Object> doProcess(Map<String, Object> context) {
        String resolvedConversationId = resolveConversationId(context, DEFAULT_CONVERSATION_ID_KEY);
        String system = applyPlaceholders(systemPrompt, context);

        List<Message> messages = resolveMessagesWithMemory(context, resolvedConversationId);

        ChatClient.ChatClientRequestSpec spec = chatClient.prompt()
                .toolCallbacks(toolCallbacks)
                .options(ToolCallingChatOptions.builder()
                        .internalToolExecutionEnabled(false)
                        .build())
                .advisors(a -> applyAdvisors(a, resolvedConversationId, context));
        if (system != null && !system.isBlank()) {
            spec = spec.system(system);
        }
        spec = spec.messages(messages);

        ChatResponse chatResponse = spec.call().chatResponse();

        AssistantMessage assistant = chatResponse.getResult().getOutput();

        List<Message> updatedMessages = new ArrayList<>(messages);
        updatedMessages.add(assistant);

        List<AssistantMessage.ToolCall> toolCalls = assistant.hasToolCalls()
                ? new ArrayList<>(assistant.getToolCalls())
                : List.of();
        String answer = assistant.hasToolCalls() ? null : assistant.getText();

        if (answer != null) {
            writeMemory(resolvedConversationId, context, assistant);
        }

        Map<String, Object> output = new HashMap<>();
        output.put(MESSAGES_KEY, updatedMessages);
        output.put(TOOL_CALLS_KEY, toolCalls);
        // answer 为 null 时不写回（FlowContext 不允许 null 值）
        output.put(ANSWER_KEY, answer);
        return output;
    }

    @SuppressWarnings("unchecked")
    private List<Message> resolveMessagesWithMemory(Map<String, Object> context, String conversationId) {
        List<Message> existing = (List<Message>) context.get(MESSAGES_KEY);
        if (existing != null && !existing.isEmpty()) {
            return existing;
        }
        // 首轮：读工作记忆历史 + 组装本轮 user
        String user = applyPlaceholders(userPrompt, context);
        if (user == null || user.isBlank()) {
            throw new StepExecuteException(STEP_NAME,
                    "No messages: userPrompt is not configured and context key 'messages' is empty");
        }
        List<Message> messages = new ArrayList<>(chatMemory.get(conversationId));
        messages.add(new UserMessage(user));
        return messages;
    }

    private void writeMemory(String conversationId, Map<String, Object> context, AssistantMessage assistant) {
        String user = applyPlaceholders(userPrompt, context);
        if (user == null || user.isBlank()) {
            return;
        }
        chatMemory.add(conversationId, List.of(new UserMessage(user), assistant));
    }

    public List<ToolCallback> getToolCallbacks() {
        return toolCallbacks;
    }

    /**
     * 构建期动态注册一个工具回调，供 {@code toolClient().tools()} 语法糖回填工具。
     */
    public void addToolCallback(ToolCallback toolCallback) {
        if (toolCallback != null) {
            toolCallbacks.add(toolCallback);
        }
    }

    /**
     * 构建期动态注册一批工具回调。
     */
    public void addToolCallbacks(List<ToolCallback> toolCallbacks) {
        if (toolCallbacks == null) {
            return;
        }
        toolCallbacks.forEach(this::addToolCallback);
    }

    public static class Builder {
        private final ChatClient chatClient;
        private String systemPrompt;
        private String userPrompt;
        private List<ToolCallback> toolCallbacks = List.of();
        private ChatMemoryMode memoryMode = ChatMemoryMode.WINDOW;
        private int maxMessages = ChatMemoryFactory.DEFAULT_MAX_MESSAGES;
        private ChatModel summaryChatModel;
        private int maxTokens = ChatMemoryFactory.DEFAULT_MAX_TOKENS;
        private int keepRecentMessages = ChatMemoryFactory.DEFAULT_KEEP_RECENT_MESSAGES;
        private String summaryPrompt;
        private Advisor historyAdvisor;
        private InputResolver inputResolver;
        private OutputResolver outputResolver = DefaultOutputResolver.identity();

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

        public Builder toolCallbacks(ToolCallback... toolCallbacks) {
            this.toolCallbacks = List.of(toolCallbacks);
            return this;
        }

        public Builder toolCallbacks(List<ToolCallback> toolCallbacks) {
            this.toolCallbacks = toolCallbacks == null ? List.of() : List.copyOf(toolCallbacks);
            return this;
        }

        public Builder memoryMode(ChatMemoryMode memoryMode) {
            this.memoryMode = memoryMode;
            return this;
        }

        public Builder maxMessages(int maxMessages) {
            this.maxMessages = maxMessages;
            return this;
        }

        public Builder summaryChatModel(ChatModel summaryChatModel) {
            this.summaryChatModel = summaryChatModel;
            return this;
        }

        public Builder maxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
            return this;
        }

        public Builder keepRecentMessages(int keepRecentMessages) {
            this.keepRecentMessages = keepRecentMessages;
            return this;
        }

        public Builder summaryPrompt(String summaryPrompt) {
            this.summaryPrompt = summaryPrompt;
            return this;
        }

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

        public ToolChatGenerationStep build() {
            ChatMemory chatMemory = ChatMemoryFactory.build(memoryMode, maxMessages,
                    summaryChatModel, maxTokens, keepRecentMessages, summaryPrompt);
            InputResolver resolved = inputResolver != null
                    ? inputResolver
                    : newPromptInputResolver(systemPrompt, userPrompt, DEFAULT_CONVERSATION_ID_KEY, MESSAGES_KEY);
            return new ToolChatGenerationStep(chatClient, systemPrompt, userPrompt,
                    toolCallbacks, chatMemory, historyAdvisor, null, resolved, outputResolver);
        }
    }
}
