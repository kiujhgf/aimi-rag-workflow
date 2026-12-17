package io.github.aimi.rag.workflow.core.step;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.StepType;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;

/**
 * Base generation step: takes prepared chat messages and produces the raw model answer.
 * Prompt assembly and result mapping are delegated to the configured resolvers.
 */
public abstract class AbstractGenerationStep extends AbstractStep {

    protected AbstractGenerationStep() {
        super();
    }

    protected AbstractGenerationStep(InputResolver inputResolver) {
        super(inputResolver);
    }

    protected AbstractGenerationStep(InputResolver inputResolver, OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
    }

    @Override
    public String getName() {
        return "generation";
    }

    @Override
    public StepType getType() {
        return StepType.GENERATION;
    }

    @Override
    public FlowCategory getCategory() {
        return FlowCategory.QUERY;
    }
}
