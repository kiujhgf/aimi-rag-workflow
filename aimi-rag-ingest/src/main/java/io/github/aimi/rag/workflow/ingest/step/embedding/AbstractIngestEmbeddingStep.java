package io.github.aimi.rag.workflow.ingest.step.embedding;

import io.github.aimi.rag.workflow.core.exception.StepExecuteException;
import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.StepType;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.core.step.AbstractStep;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 嵌入步骤基类：从输入 Map 取待嵌入文本，调用子类 {@link #embed(List)} 生成向量。
 *
 * <p>输出 Map 同时携带 {@code vectors} 与输入中的 {@code chunks}，便于
 * {@code ChunkEmbeddingOutputResolver} 把向量回填到分块。</p>
 */
public abstract class AbstractIngestEmbeddingStep extends AbstractStep {

    /** 待嵌入文本列表在输入/输出 Map 中的 key。 */
    public static final String TEXTS_KEY = "texts";

    /** 分块列表在输入/输出 Map 中的 key。 */
    public static final String CHUNKS_KEY = "chunks";

    /** 向量列表在输出 Map 中的 key。 */
    public static final String VECTORS_KEY = "vectors";

    protected AbstractIngestEmbeddingStep() {
        super();
    }

    protected AbstractIngestEmbeddingStep(InputResolver inputResolver) {
        super(inputResolver);
    }

    protected AbstractIngestEmbeddingStep(InputResolver inputResolver, OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
    }

    @Override
    public String getName() {
        return "embedding";
    }

    @Override
    public StepType getType() {
        return StepType.EMBEDDING;
    }

    @Override
    public FlowCategory getCategory() {
        return FlowCategory.INGEST;
    }

    @Override
    @SuppressWarnings("unchecked")
    protected Map<String, Object> doProcess(Map<String, Object> input) throws StepExecuteException {
        List<String> texts = (List<String>) input.get(TEXTS_KEY);
        Map<String, Object> output = new HashMap<>();
        output.put(VECTORS_KEY, embed(texts));
        output.put(CHUNKS_KEY, input.get(CHUNKS_KEY));
        return output;
    }

    /**
     * 子类实现的真正嵌入逻辑。
     */
    protected abstract List<float[]> embed(List<String> texts) throws StepExecuteException;
}
