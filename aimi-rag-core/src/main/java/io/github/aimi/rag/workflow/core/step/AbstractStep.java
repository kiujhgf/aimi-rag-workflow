package io.github.aimi.rag.workflow.core.step;

import io.github.aimi.rag.workflow.core.exception.ResolveInputException;
import io.github.aimi.rag.workflow.core.exception.StepExecuteException;
import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.core.model.FlowContextKeys;
import io.github.aimi.rag.workflow.core.model.StepStatus;
import io.github.aimi.rag.workflow.core.resolver.DefaultInputResolver;
import io.github.aimi.rag.workflow.core.resolver.DefaultOutputResolver;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;

import java.util.Map;

/**
 * 以统一 {@code Map<String, Object>} 契约实现的步骤基类。
 *
 * <p>输入由 {@link InputResolver} 从 context 复制为独立 Map，输出由 {@link OutputResolver}
 * 写回 context；子类 {@link #doProcess(Map)} 不直接接触 {@link FlowContext}。</p>
 */
public abstract class AbstractStep implements Step<Map<String, Object>, Map<String, Object>> {

    protected InputResolver inputResolver;
    protected OutputResolver outputResolver;
    protected StepStatus status = StepStatus.FINISHED;

    protected int retryTimes = 1;
    protected Class<? extends Throwable>[] retryableExceptions = new Class[]{Exception.class};

    protected AbstractStep() {
        this.inputResolver = DefaultInputResolver.empty(getName());
        this.outputResolver = DefaultOutputResolver.identity();
    }

    protected AbstractStep(InputResolver inputResolver) {
        this.inputResolver = inputResolver;
        this.outputResolver = DefaultOutputResolver.identity();
    }

    protected AbstractStep(InputResolver inputResolver, OutputResolver outputResolver) {
        this.inputResolver = inputResolver;
        this.outputResolver = outputResolver;
    }

    @Override
    public FlowCategory getCategory() {
        return FlowCategory.INGEST;
    }

    @Override
    public Map<String, Object> resolveInput(FlowContext context) throws ResolveInputException {
        return inputResolver.resolve(context.getAll());
    }

    @Override
    public void resolveOutput(Map<String, Object> output, FlowContext context) {
        outputResolver.resolve(output, context);
    }

    @Override
    public StepStatus process(FlowContext context) throws StepExecuteException {
        context.set(FlowContextKeys.CURRENT_STEP, getName());
        int attempts = 0;
        Exception lastException = null;

        while (attempts < retryTimes) {
            try {
                Map<String, Object> contextMap = context.getAll();
                inputResolver.validate(contextMap);
                Map<String, Object> input = inputResolver.resolve(contextMap);
                Map<String, Object> output = doProcess(input);
                resolveOutput(output, context);
                this.status = StepStatus.FINISHED;
                return this.status;
            } catch (Exception e) {
                lastException = e;
                attempts++;
                if (attempts >= retryTimes || !isRetryable(e)) {
                    this.status = StepStatus.FAILED;
                    throw new StepExecuteException(getName(), e);
                }
            }
        }

        this.status = StepStatus.FAILED;
        throw new StepExecuteException(getName(), lastException);
    }

    private boolean isRetryable(Exception e) {
        for (Class<? extends Throwable> clazz : retryableExceptions) {
            if (clazz.isInstance(e)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 具体业务逻辑：输入来自 {@link InputResolver}，返回的 Map 交由 {@link OutputResolver} 写回 context。
     */
    protected abstract Map<String, Object> doProcess(Map<String, Object> input) throws StepExecuteException;

    @Override
    public StepStatus getStatus() {
        return status;
    }

    @Override
    public int getRetryTimes() {
        return retryTimes;
    }

    @Override
    public void setRetryTimes(int retryTimes) {
        this.retryTimes = retryTimes;
    }

    @Override
    public Class<? extends Throwable>[] getRetryableExceptions() {
        return retryableExceptions;
    }
}
