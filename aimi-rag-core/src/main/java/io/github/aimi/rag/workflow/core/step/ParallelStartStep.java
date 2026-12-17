package io.github.aimi.rag.workflow.core.step;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.StepType;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ParallelStartStep extends AbstractStep {

    private ExecutorService executorService;
    private boolean internalExecutor = false;
    private String regionId;

    public ParallelStartStep() {
        this(null);
    }

    public ParallelStartStep(ExecutorService executorService) {
        this.executorService = executorService;
    }

    @Override
    public String getName() {
        return "PARALLEL_START";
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
        if (executorService == null || (internalExecutor && executorService.isShutdown())) {
            executorService = Executors.newCachedThreadPool();
            internalExecutor = true;
        }
        return Map.of();
    }

    public ExecutorService getExecutorService() {
        return executorService;
    }

    public boolean isInternalExecutor() {
        return internalExecutor;
    }

    public String getRegionId() {
        return regionId;
    }

    public void setRegionId(String regionId) {
        this.regionId = regionId;
    }

    public void shutdownExecutor() {
        if (internalExecutor && executorService != null) {
            executorService.shutdown();
        }
    }
}
