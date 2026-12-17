package io.github.aimi.rag.workflow.core.step;

import io.github.aimi.rag.workflow.core.flow.ContextMerger;
import io.github.aimi.rag.workflow.core.flow.LastWriteWinsMerger;
import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.core.model.StepType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ParallelEndStep extends AbstractStep {

    private final ContextMerger merger;
    private final List<FlowContext> subContexts = new ArrayList<>();
    private String regionId;

    public ParallelEndStep() {
        this(new LastWriteWinsMerger());
    }

    public ParallelEndStep(ContextMerger merger) {
        this.merger = merger != null ? merger : new LastWriteWinsMerger();
    }

    public void addSubContext(FlowContext subContext) {
        subContexts.add(subContext);
    }

    public void clearSubContexts() {
        subContexts.clear();
    }

    public String getRegionId() {
        return regionId;
    }

    public void setRegionId(String regionId) {
        this.regionId = regionId;
    }

    @Override
    public String getName() {
        return "PARALLEL_END";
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
        // 合并结果先落到临时 context，再作为输出 Map 由 outputResolver 写回真实 context
        FlowContext merged = FlowContext.create();
        merger.merge(merged, subContexts);
        return new HashMap<>(merged.getAll());
    }
}
