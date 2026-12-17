package io.github.aimi.rag.workflow.ingest.step.input;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.StepType;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.core.step.AbstractStep;

public abstract class AbstractInputStep extends AbstractStep {

    protected AbstractInputStep() {
        super();
    }

    protected AbstractInputStep(InputResolver inputResolver) {
        super(inputResolver);
    }

    protected AbstractInputStep(InputResolver inputResolver, OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
    }

    @Override
    public StepType getType() {
        return StepType.INPUT;
    }

    @Override
    public FlowCategory getCategory() {
        return FlowCategory.INGEST;
    }
}
