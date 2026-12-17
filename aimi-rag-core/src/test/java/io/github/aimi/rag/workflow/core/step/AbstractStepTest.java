package io.github.aimi.rag.workflow.core.step;

import io.github.aimi.rag.workflow.core.exception.StepExecuteException;
import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.core.model.StepStatus;
import io.github.aimi.rag.workflow.core.model.StepType;
import io.github.aimi.rag.workflow.core.resolver.DefaultInputResolver;
import io.github.aimi.rag.workflow.core.resolver.DefaultOutputResolver;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AbstractStepTest {

    private static class EchoStep extends AbstractStep {

        private final List<Map<String, Object>> inputs = new ArrayList<>();

        EchoStep(InputResolver inputResolver, OutputResolver outputResolver) {
            super(inputResolver, outputResolver);
        }

        @Override
        public String getName() {
            return "echo";
        }

        @Override
        public StepType getType() {
            return StepType.INPUT;
        }

        @Override
        protected Map<String, Object> doProcess(Map<String, Object> input) {
            inputs.add(input);
            Map<String, Object> output = new HashMap<>();
            output.put("result", input.get("value"));
            output.put("extra", null);
            return output;
        }
    }

    @Test
    void shouldResolveInputAndWriteMappedOutput() throws Exception {
        EchoStep step = new EchoStep(
                DefaultInputResolver.of("echo", "value"),
                DefaultOutputResolver.of("result", "out"));

        FlowContext context = FlowContext.create().set("value", "v");
        StepStatus status = step.process(context);

        assertEquals(StepStatus.FINISHED, status);
        assertEquals("v", context.get("out"));
        assertFalse(context.contains("result"));
        assertEquals("v", step.inputs.get(0).get("value"));
    }

    @Test
    void shouldSkipNullOutputValues() throws Exception {
        EchoStep step = new EchoStep(
                DefaultInputResolver.of("echo", "value"),
                DefaultOutputResolver.identity());

        FlowContext context = FlowContext.create().set("value", "v");
        step.process(context);

        assertEquals("v", context.get("result"));
        assertFalse(context.contains("extra"));
    }

    @Test
    void shouldReturnInputFromContextSnapshot() throws Exception {
        EchoStep step = new EchoStep(DefaultInputResolver.of("echo", "value"), DefaultOutputResolver.identity());
        FlowContext context = FlowContext.create().set("value", "v");

        Map<String, Object> input = step.resolveInput(context);

        assertEquals(Map.of("value", "v"), input);
    }

    @Test
    void shouldRetryThenFail() {
        AbstractStep step = new AbstractStep(DefaultInputResolver.empty("failing")) {
            private int attempts = 0;

            @Override
            public String getName() {
                return "failing";
            }

            @Override
            public StepType getType() {
                return StepType.INPUT;
            }

            @Override
            protected Map<String, Object> doProcess(Map<String, Object> input) {
                attempts++;
                throw new IllegalStateException("boom " + attempts);
            }
        };
        step.setRetryTimes(3);

        assertThrows(StepExecuteException.class, () -> step.process(FlowContext.create()));
        assertEquals(StepStatus.FAILED, step.getStatus());
    }
}
