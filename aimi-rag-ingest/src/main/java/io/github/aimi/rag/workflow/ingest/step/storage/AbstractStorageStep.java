package io.github.aimi.rag.workflow.ingest.step.storage;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.StepType;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.core.step.AbstractStep;

public abstract class AbstractStorageStep extends AbstractStep {

    /** 输入 Map 中待存储条目列表的 key。 */
    public static final String ITEMS_KEY = "items";

    /** 默认输出到上下文中的存储结果 key。 */
    public static final String STORAGE_RESULT_KEY = "storage_result";

    protected AbstractStorageStep() {
        super();
    }

    protected AbstractStorageStep(InputResolver inputResolver) {
        super(inputResolver);
    }

    protected AbstractStorageStep(InputResolver inputResolver, OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
    }

    @Override
    public StepType getType() {
        return StepType.STORAGE;
    }

    @Override
    public FlowCategory getCategory() {
        return FlowCategory.INGEST;
    }
}
