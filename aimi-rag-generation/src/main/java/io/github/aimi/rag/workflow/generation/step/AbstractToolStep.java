package io.github.aimi.rag.workflow.generation.step;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.StepType;
import io.github.aimi.rag.workflow.core.resolver.DefaultInputResolver;
import io.github.aimi.rag.workflow.core.resolver.DefaultOutputResolver;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.core.step.AbstractStep;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 工具即 Step 的双视图抽象基类：同一个实现既可作为 Spring AI {@link ToolCallback}
 * 被模型调用，也可作为 {@link io.github.aimi.rag.workflow.core.step.Step} 由 {@code Flow.execute()} 执行。
 *
 * <p>两条调用链最终汇聚到 {@link #executeTool(String, ToolContext)}：</p>
 * <ul>
 *     <li>模型侧：{@code ToolCallback.call(toolInput[, toolContext])} → {@code executeTool}</li>
 *     <li>Flow 侧：{@code process() → doProcess() → call() → executeTool}</li>
 * </ul>
 *
 * <p>默认输入 Map 仅含 {@code tool_args}（工具入参）；输出 Map 为
 * {@code {tool_result: ...}}，由 outputResolver 写回 context。如需让工具访问更多
 * context 字段，通过 {@link #AbstractToolStep(ToolDefinition, InputResolver, OutputResolver)}
 * 传入自定义 inputResolver。</p>
 */
public abstract class AbstractToolStep extends AbstractStep implements ToolCallback {

    /** 工具入参在输入 Map 中的 key。 */
    public static final String TOOL_ARGS_KEY = "tool_args";

    /** 工具结果在输出 Map 中的 key。 */
    public static final String TOOL_RESULT_KEY = "tool_result";

    private final ToolDefinition toolDefinition;

    protected AbstractToolStep(ToolDefinition toolDefinition) {
        this(toolDefinition,
                DefaultInputResolver.of(toolDefinition.name(), TOOL_ARGS_KEY),
                DefaultOutputResolver.identity());
    }

    protected AbstractToolStep(ToolDefinition toolDefinition,
                               InputResolver inputResolver,
                               OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
        this.toolDefinition = Objects.requireNonNull(toolDefinition, "toolDefinition must not be null");
    }

    // ── ToolCallback 视图：被模型 / ToolCallingManager 调用 ──

    @Override
    public ToolDefinition getToolDefinition() {
        return toolDefinition;
    }

    @Override
    public String call(String toolInput) {
        return call(toolInput, null);
    }

    @Override
    public String call(String toolInput, ToolContext toolContext) {
        return executeTool(toolInput, toolContext);
    }

    // ── Step 视图：被 Flow.execute() 调用 ──

    @Override
    protected Map<String, Object> doProcess(Map<String, Object> input) {
        String toolInput = (String) input.get(TOOL_ARGS_KEY);
        String result = call(toolInput, new ToolContext(input));
        Map<String, Object> output = new HashMap<>();
        output.put(TOOL_RESULT_KEY, result);
        return output;
    }

    @Override
    public String getName() {
        return toolDefinition.name();
    }

    @Override
    public StepType getType() {
        return StepType.TOOL;
    }

    @Override
    public FlowCategory getCategory() {
        return FlowCategory.QUERY;
    }

    /**
     * 子类实现的真正工具逻辑。
     *
     * @param toolInput   工具入参的 JSON 字符串
     * @param toolContext 运行时上下文（Flow 执行时由输入 Map 桥接而来，模型调用时为
     *                    {@link org.springframework.ai.chat.model.ToolContext} 原始值，可为 null）
     * @return 回传给模型的工具结果字符串
     */
    protected abstract String executeTool(String toolInput, ToolContext toolContext);
}
