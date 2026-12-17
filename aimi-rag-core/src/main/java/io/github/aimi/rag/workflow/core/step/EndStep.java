package io.github.aimi.rag.workflow.core.step;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.StepType;

import java.util.Map;

public class EndStep extends AbstractStep {

    public static final EndStep INSTANCE = new EndStep();

    private EndStep() {
    }

    @Override
    public String getName() {
        return "END";
    }

    @Override
    public StepType getType() {
        return StepType.END;
    }

    @Override
    public FlowCategory getCategory() {
        return FlowCategory.INGEST;
    }

    @Override
    protected Map<String, Object> doProcess(Map<String, Object> input) {
        return Map.of();
    }
}
