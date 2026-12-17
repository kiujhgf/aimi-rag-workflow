package io.github.aimi.rag.workflow.ingest.step.input;

import io.github.aimi.rag.workflow.core.exception.StepExecuteException;
import io.github.aimi.rag.workflow.core.resolver.DefaultInputResolver;
import io.github.aimi.rag.workflow.core.resolver.DefaultOutputResolver;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;

import java.util.Collections;
import java.util.Map;

public class StringInputStep extends AbstractInputStep {

    /** 上下文中的输入 key。 */
    public static final String INPUT_KEY = "input";

    /** 输出到上下文中的文本列表 key。 */
    public static final String TEXTS_KEY = "texts";

    private StringInputStep(InputResolver inputResolver, OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    public String getName() {
        return "string-input";
    }

    @Override
    protected Map<String, Object> doProcess(Map<String, Object> input) throws StepExecuteException {
        return Collections.singletonMap(TEXTS_KEY, input.get(INPUT_KEY));
    }

    public static class Builder {
        private InputResolver inputResolver = DefaultInputResolver.of("string-input", INPUT_KEY);
        private OutputResolver outputResolver = DefaultOutputResolver.identity();

        private Builder() {}

        public Builder inputResolver(InputResolver inputResolver) {
            this.inputResolver = inputResolver;
            return this;
        }

        public Builder outputResolver(OutputResolver outputResolver) {
            this.outputResolver = outputResolver;
            return this;
        }

        public StringInputStep build() {
            return new StringInputStep(inputResolver, outputResolver);
        }
    }
}
