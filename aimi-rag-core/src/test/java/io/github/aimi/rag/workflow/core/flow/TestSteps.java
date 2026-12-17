package io.github.aimi.rag.workflow.core.flow;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.core.model.StepStatus;
import io.github.aimi.rag.workflow.core.model.StepType;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.step.AbstractStep;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Test step utilities shared across flow tests.
 */
public final class TestSteps {

    private TestSteps() {
    }

    /** 复制整个 context 的输入解析器（测试用）。 */
    public static InputResolver copyAllResolver() {
        return new InputResolver() {
            @Override
            public Map<String, Object> resolve(Map<String, Object> context) {
                return new HashMap<>(context);
            }

            @Override
            public void validate(Map<String, Object> context) {
            }
        };
    }

    /**
     * A simple step that records its execution and optionally writes a value to context.
     */
    public static class SimpleStep extends AbstractStep {

        private final String stepName;
        private final String contextKey;
        private final String contextValue;
        private final List<Map<String, Object>> executedInputs = new ArrayList<>();
        private int executionCount = 0;

        public SimpleStep(String stepName) {
            this(stepName, null, null);
        }

        public SimpleStep(String stepName, String contextKey, String contextValue) {
            super(copyAllResolver());
            this.stepName = stepName;
            this.contextKey = contextKey;
            this.contextValue = contextValue;
        }

        @Override
        public String getName() {
            return stepName;
        }

        @Override
        public StepType getType() {
            return StepType.INPUT;
        }

        @Override
        public FlowCategory getCategory() {
            return FlowCategory.INGEST;
        }

        @Override
        protected Map<String, Object> doProcess(Map<String, Object> input) {
            executionCount++;
            executedInputs.add(input);
            Map<String, Object> output = new HashMap<>();
            if (contextKey != null && contextValue != null) {
                output.put(contextKey, contextValue);
            }
            return output;
        }

        public int getExecutionCount() {
            return executionCount;
        }

        public List<Map<String, Object>> getExecutedContexts() {
            return executedInputs;
        }
    }

    /**
     * A step that fails on first N attempts, then succeeds (for retry testing).
     */
    public static class RetryableFailingStep extends AbstractStep {

        private final String stepName;
        private final int failTimes;
        private int attempts = 0;

        public RetryableFailingStep(String stepName, int failTimes) {
            super();
            this.stepName = stepName;
            this.failTimes = failTimes;
        }

        @Override
        public String getName() {
            return stepName;
        }

        @Override
        public StepType getType() {
            return StepType.INPUT;
        }

        @Override
        public FlowCategory getCategory() {
            return FlowCategory.INGEST;
        }

        @Override
        protected Map<String, Object> doProcess(Map<String, Object> input) {
            attempts++;
            if (attempts <= failTimes) {
                throw new RuntimeException("Simulated failure attempt " + attempts);
            }
            return Map.of();
        }

        public int getAttempts() {
            return attempts;
        }
    }

    /**
     * A step that always fails.
     */
    public static class AlwaysFailingStep extends AbstractStep {

        private final String stepName;

        public AlwaysFailingStep(String stepName) {
            super();
            this.stepName = stepName;
        }

        @Override
        public String getName() {
            return stepName;
        }

        @Override
        public StepType getType() {
            return StepType.INPUT;
        }

        @Override
        public FlowCategory getCategory() {
            return FlowCategory.INGEST;
        }

        @Override
        protected Map<String, Object> doProcess(Map<String, Object> input) {
            throw new RuntimeException("Always fails");
        }
    }

    /**
     * A step that sets status to END (terminate flow early).
     */
    public static class EndStepAction extends AbstractStep {

        private final String stepName;

        public EndStepAction(String stepName) {
            super();
            this.stepName = stepName;
        }

        @Override
        public String getName() {
            return stepName;
        }

        @Override
        public StepType getType() {
            return StepType.INPUT;
        }

        @Override
        public FlowCategory getCategory() {
            return FlowCategory.INGEST;
        }

        @Override
        protected Map<String, Object> doProcess(Map<String, Object> input) {
            return Map.of();
        }

        @Override
        public StepStatus process(FlowContext context) {
            super.process(context);
            this.status = StepStatus.END;
            return StepStatus.END;
        }
    }
}
