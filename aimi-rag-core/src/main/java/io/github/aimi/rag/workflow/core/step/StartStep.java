package io.github.aimi.rag.workflow.core.step;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.StepType;

import java.util.Map;

public class StartStep extends AbstractStep {

    public static final StartStep INSTANCE = new StartStep();

    private StartStep() {
    }

    @Override
    public String getName() {
        return "START";
    }

    @Override
    public StepType getType() {
        return StepType.START;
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
