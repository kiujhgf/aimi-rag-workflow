package io.github.aimi.rag.workflow.generation.step;

import io.github.aimi.rag.workflow.core.exception.StepExecuteException;
import io.github.aimi.rag.workflow.core.model.FlowContextKeys;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.core.step.AbstractGenerationStep;
import io.github.aimi.rag.workflow.generation.advisor.ChatHistoryRecordingAdvisor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 聊天类生成步骤的公共父类，继承 core 的 {@link AbstractGenerationStep}。
 *
 * <p>承载 prompt 组装、advisor 装配、会话 id 兜底、工作记忆 advisor 构建与
 * OpenAI 便捷构建等公共逻辑，供 {@link ChatGenerationStep}、
 * {@link StructuredChatGenerationStep}、{@link ToolChatGenerationStep} 复用。</p>
 *
 * <p>子类差异：是否流式、是否结构化输出、是否工具调用，以及是否挂载工作记忆 advisor。</p>
 */
public abstract class AbstractChatGenerationStep extends AbstractGenerationStep {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z_][A-Za-z0-9_]*)}");

    protected final ChatClient chatClient;
    protected final String systemPrompt;
    protected final String userPrompt;
    protected final ChatMemory chatMemory;
    protected final String defaultConversationId;
    protected final Advisor historyAdvisor;
    protected final String model;

    protected AbstractChatGenerationStep(ChatClient chatClient,
                                         String systemPrompt,
                                         String userPrompt,
                                         ChatMemory chatMemory,
                                         Advisor historyAdvisor,
                                         String model,
                                         InputResolver inputResolver,
                                         OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
        this.chatClient = Objects.requireNonNull(chatClient, "chatClient must not be null");
        this.systemPrompt = systemPrompt;
        this.userPrompt = userPrompt;
        this.chatMemory = Objects.requireNonNull(chatMemory, "chatMemory must not be null");
        this.defaultConversationId = UUID.randomUUID().toString();
        this.historyAdvisor = historyAdvisor;
        this.model = model;
    }

    /**
     * 会话 id 兜底：从输入 Map 读取指定 key，缺失或为空时使用构建期 UUID。
     */
    protected String resolveConversationId(Map<String, Object> context, String key) {
        String conversationId = (String) context.get(key);
        return (conversationId == null || conversationId.isBlank())
                ? defaultConversationId
                : conversationId;
    }

    /**
     * 设置 advisor 公共参数（conversationId / executionId / model），
     * 并依次挂载 {@link #historyAdvisor} 与传入的非空额外 advisor。
     */
    protected void applyAdvisors(ChatClient.AdvisorSpec spec, String conversationId,
                                 Map<String, Object> context, Advisor... extraAdvisors) {
        spec.param(ChatMemory.CONVERSATION_ID, conversationId);
        String executionId = (String) context.get(FlowContextKeys.EXECUTION_ID);
        if (executionId != null) {
            spec.param(ChatHistoryRecordingAdvisor.CONTEXT_KEY_EXECUTION_ID, executionId);
        }
        if (model != null) {
            spec.param(ChatHistoryRecordingAdvisor.CONTEXT_KEY_MODEL, model);
        }

        List<Advisor> effective = new ArrayList<>();
        if (historyAdvisor != null) {
            effective.add(historyAdvisor);
        }
        for (Advisor advisor : extraAdvisors) {
            if (advisor != null) {
                effective.add(advisor);
            }
        }
        spec.advisors(effective);
    }

    /**
     * prompt 占位符替换：{@code {key}} 从输入 Map 取值，未命中保留原样。
     */
    protected String applyPlaceholders(String template, Map<String, Object> context) {
        if (template == null) {
            return null;
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            Object value = context.get(matcher.group(1));
            String replacement = value != null ? value.toString() : matcher.group();
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * 组装本轮消息：{@code input} 非空时原样透传；否则先拼 systemPrompt 再拼 userPrompt；
     * 两者都为空时抛 {@link StepExecuteException}。
     */
    protected List<Message> resolveMessages(List<Message> input, Map<String, Object> context) {
        if (input != null && !input.isEmpty()) {
            return input;
        }

        List<Message> messages = new ArrayList<>();
        String system = applyPlaceholders(systemPrompt, context);
        if (system != null && !system.isBlank()) {
            messages.add(new SystemMessage(system));
        }
        String user = applyPlaceholders(userPrompt, context);
        if (user != null && !user.isBlank()) {
            messages.add(new UserMessage(user));
        }

        if (messages.isEmpty()) {
            throw new StepExecuteException(getName(),
                    "No messages: context key 'messages' is empty and neither systemPrompt nor userPrompt is configured");
        }
        return messages;
    }

    /**
     * 基于 {@link #chatMemory} 构建标准工作记忆 advisor。
     * 工具调用类步骤（手动读写记忆）可不使用。
     */
    protected MessageChatMemoryAdvisor buildMemoryAdvisor() {
        return MessageChatMemoryAdvisor.builder(chatMemory).build();
    }

    /**
     * OpenAI 便捷构建：统一开启 {@code streamUsage(true)}，供各 {@code ConfigurableBuilder} 复用。
     */
    protected static OpenAiChatModel createOpenAiChatModel(String apiKey, String baseUrl, String model) {
        OpenAiApi.Builder apiBuilder = OpenAiApi.builder().apiKey(apiKey);
        if (baseUrl != null && !baseUrl.isEmpty()) {
            apiBuilder.baseUrl(baseUrl);
        }
        OpenAiChatOptions chatOptions = OpenAiChatOptions.builder()
                .model(model)
                .streamUsage(true)
                .build();
        return new OpenAiChatModel(apiBuilder.build(), chatOptions, null, null, null);
    }

    public String getSystemPrompt() {
        return systemPrompt;
    }

    public String getUserPrompt() {
        return userPrompt;
    }

    public ChatMemory getChatMemory() {
        return chatMemory;
    }

    /**
     * 构造默认的 prompt 输入解析器：提取 prompt 模板中的占位符 key，加上 executionId
     * 与调用方传入的额外固定 key。
     */
    protected static InputResolver newPromptInputResolver(String systemPrompt, String userPrompt, String... extraKeys) {
        PromptInputResolver.Builder builder = PromptInputResolver.builder()
                .prompt(systemPrompt)
                .prompt(userPrompt)
                .key(FlowContextKeys.EXECUTION_ID);
        for (String key : extraKeys) {
            builder.key(key);
        }
        return builder.build();
    }
}
