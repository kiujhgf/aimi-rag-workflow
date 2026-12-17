package io.github.aimi.rag.workflow.ingest.step.embedding.resolver;

import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.ingest.model.Chunk;
import io.github.aimi.rag.workflow.ingest.model.Embedding;
import io.github.aimi.rag.workflow.ingest.model.TextToEmbed;
import io.github.aimi.rag.workflow.ingest.step.embedding.AbstractIngestEmbeddingStep;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Distributes embedding vectors back to chunks: the first empty-name vector becomes the
 * primary vector, each non-empty-name vector is written to metadata as {@code <name>_vector}.
 * A chunk without texts to embed falls back to its content as the primary vector.
 *
 * <p>分块列表来自 {@code doProcess} 的输出 Map（由输入解析器透传），因此本解析器无需读取 context。</p>
 */
public class ChunkEmbeddingOutputResolver implements OutputResolver {

    private final String chunkKey;
    private final String embeddingKey;

    public ChunkEmbeddingOutputResolver(String chunkKey, String embeddingKey) {
        this.chunkKey = chunkKey;
        this.embeddingKey = embeddingKey;
    }

    @Override
    public void resolve(Map<String, Object> outputs, FlowContext context) {
        Object chunksValue = outputs.get(chunkKey);
        Object vectorsValue = outputs.get(AbstractIngestEmbeddingStep.VECTORS_KEY);
        if (!(chunksValue instanceof List<?> list) || !(vectorsValue instanceof List<?> vectors)) {
            context.set(embeddingKey, List.of());
            return;
        }

        int index = 0;
        List<Embedding> embeddings = new ArrayList<>(list.size());
        for (Object element : list) {
            Chunk chunk = (Chunk) element;
            float[] primary = null;
            List<TextToEmbed> items = chunk.getTextsToEmbed();
            if (items == null || items.isEmpty()) {
                primary = (float[]) vectors.get(index++);
            } else {
                for (TextToEmbed item : items) {
                    float[] vector = (float[]) vectors.get(index++);
                    if (item.getName() == null || item.getName().isEmpty()) {
                        if (primary == null) {
                            primary = vector;
                        }
                    } else {
                        chunk.getMetadata().put(item.getName() + "_vector", toFloatList(vector));
                    }
                }
            }
            embeddings.add(new Embedding(chunk, primary));
        }
        context.set(embeddingKey, embeddings);
    }

    private static List<Float> toFloatList(float[] vector) {
        List<Float> result = new ArrayList<>(vector.length);
        for (float f : vector) {
            result.add(f);
        }
        return result;
    }
}
