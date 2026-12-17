package io.github.aimi.rag.workflow.core.flow;

import io.github.aimi.rag.workflow.core.flow.TestSteps.SimpleStep;
import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.core.model.FlowDecider;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class NestedFlowTest {

    @Test
    void shouldResetInnerLoopCounterEachOuterIteration() {
        SimpleStep outerBody = new SimpleStep("outer-body");
        SimpleStep innerBody = new SimpleStep("inner-body");
        AtomicInteger innerIterations = new AtomicInteger(0);

        FlowDecider inner = ctx -> innerIterations.incrementAndGet() < 3 ? "LOOP" : "EXIT";
        FlowDecider outer = ctx -> {
            innerIterations.set(0);
            return ctx.incrementCounter("outer") < 3 ? "LOOP" : "EXIT";
        };

        Flow flow = FlowBuilder.create()
                .start()
                .loop(outer)
                .step(outerBody)
                .loop(inner, LoopConfig.max(5))
                .step(innerBody)
                .endLoop()
                .endLoop()
                .end()
                .build();

        flow.execute(FlowContext.create());

        assertEquals(3, outerBody.getExecutionCount());
        assertEquals(9, innerBody.getExecutionCount());
    }

    @Test
    void shouldExecuteLoopInsideParallelBranch() {
        SimpleStep loopBody = new SimpleStep("loop-body");
        SimpleStep other = new SimpleStep("other");
        FlowDecider loopDecider = ctx -> ctx.incrementCounter("loop") < 2 ? "LOOP" : "EXIT";

        Flow flow = FlowBuilder.create()
                .start()
                .parallel()
                .on()
                .loop(loopDecider)
                .step(loopBody)
                .endLoop()
                .on()
                .step(other)
                .endParallel()
                .end()
                .build();

        flow.execute(FlowContext.create());

        assertEquals(2, loopBody.getExecutionCount());
        assertEquals(1, other.getExecutionCount());
    }

    @Test
    void shouldExecuteNestedParallel() {
        SimpleStep a1 = new SimpleStep("a1", "a1", "va1");
        SimpleStep a2 = new SimpleStep("a2", "a2", "va2");
        SimpleStep b1 = new SimpleStep("b1", "b1", "vb1");

        Flow flow = FlowBuilder.create()
                .start()
                .parallel()
                .on()
                .parallel()
                .on()
                .step(a1)
                .on()
                .step(a2)
                .endParallel()
                .on()
                .step(b1)
                .endParallel()
                .end()
                .build();

        FlowContext context = flow.execute(FlowContext.create());

        assertEquals(1, a1.getExecutionCount());
        assertEquals(1, a2.getExecutionCount());
        assertEquals(1, b1.getExecutionCount());
        assertEquals("va1", context.<String>get("a1"));
        assertEquals("va2", context.<String>get("a2"));
        assertEquals("vb1", context.<String>get("b1"));
    }

    @Test
    void shouldExecuteLoopParallelLoopNesting() {
        SimpleStep outerBody = new SimpleStep("outer-body");
        SimpleStep innerA = new SimpleStep("inner-a");
        SimpleStep innerB = new SimpleStep("inner-b");
        FlowDecider outer = ctx -> ctx.incrementCounter("outer") < 2 ? "LOOP" : "EXIT";
        FlowDecider inner = ctx -> ctx.incrementCounter("inner") < 2 ? "LOOP" : "EXIT";

        Flow flow = FlowBuilder.create()
                .start()
                .loop(outer)
                .step(outerBody)
                .parallel()
                .on()
                .loop(inner)
                .step(innerA)
                .endLoop()
                .on()
                .step(innerB)
                .endParallel()
                .endLoop()
                .end()
                .build();

        flow.execute(FlowContext.create());

        assertEquals(2, outerBody.getExecutionCount());
        assertEquals(4, innerA.getExecutionCount());
        assertEquals(2, innerB.getExecutionCount());
    }
}
