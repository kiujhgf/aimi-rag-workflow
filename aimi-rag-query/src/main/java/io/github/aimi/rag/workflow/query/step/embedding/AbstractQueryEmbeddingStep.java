package io.github.aimi.rag.workflow.query.step.embedding;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.StepType;
import io.github.aimi.rag.workflow.core.resolver.DefaultInputResolver;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.core.step.AbstractStep;

public abstract class AbstractQueryEmbeddingStep extends AbstractStep {

    /** 上下文中的查询文本 key。 */
    public static final String QUERY_TEXT_KEY = "query_text";

    /** 输出到上下文中的查询向量 key。 */
    public static final String QUERY_VECTOR_KEY = "query_vector";

    protected AbstractQueryEmbeddingStep() {
        super(DefaultInputResolver.of("query-embedding", QUERY_TEXT_KEY));
    }

    protected AbstractQueryEmbeddingStep(InputResolver inputResolver) {
        super(inputResolver);
    }

    protected AbstractQueryEmbeddingStep(InputResolver inputResolver, OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
    }

    @Override
    public String getName() {
        return "query-embedding";
    }

    @Override
    public StepType getType() {
        return StepType.EMBEDDING;
    }

    @Override
    public FlowCategory getCategory() {
        return FlowCategory.QUERY;
    }
}
