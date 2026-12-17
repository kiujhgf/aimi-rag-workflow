package io.github.aimi.rag.workflow.query.step.retrieval;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.StepType;
import io.github.aimi.rag.workflow.core.resolver.DefaultInputResolver;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.core.step.AbstractStep;

public abstract class AbstractRetrievalStep extends AbstractStep {

    /** 上下文中的查询向量 key。 */
    public static final String QUERY_VECTOR_KEY = "query_vector";

    /** 输出到上下文中的检索结果 key。 */
    public static final String RETRIEVAL_RESULT_KEY = "retrieval_result";

    protected AbstractRetrievalStep() {
        super(DefaultInputResolver.of("retrieval", QUERY_VECTOR_KEY));
    }

    protected AbstractRetrievalStep(InputResolver inputResolver) {
        super(inputResolver);
    }

    protected AbstractRetrievalStep(InputResolver inputResolver, OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
    }

    @Override
    public String getName() {
        return "retrieval";
    }

    @Override
    public StepType getType() {
        return StepType.RETRIEVAL;
    }

    @Override
    public FlowCategory getCategory() {
        return FlowCategory.QUERY;
    }
}
