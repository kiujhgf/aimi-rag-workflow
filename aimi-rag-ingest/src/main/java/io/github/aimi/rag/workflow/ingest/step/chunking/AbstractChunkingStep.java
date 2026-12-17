package io.github.aimi.rag.workflow.ingest.step.chunking;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.StepType;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.core.step.AbstractStep;

public abstract class AbstractChunkingStep extends AbstractStep {

    protected AbstractChunkingStep() {
        super();
    }

    protected AbstractChunkingStep(InputResolver inputResolver) {
        super(inputResolver);
    }

    protected AbstractChunkingStep(InputResolver inputResolver, OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
    }

    @Override
    public StepType getType() {
        return StepType.CHUNKING;
    }

    @Override
    public FlowCategory getCategory() {
        return FlowCategory.INGEST;
    }
}
