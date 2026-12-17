package io.github.aimi.rag.workflow.ingest.step.embedding.resolver;

import io.github.aimi.rag.workflow.core.exception.ResolveInputException;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.ingest.model.Chunk;
import io.github.aimi.rag.workflow.ingest.model.TextToEmbed;
import io.github.aimi.rag.workflow.ingest.step.embedding.AbstractIngestEmbeddingStep;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects the texts to embed from every chunk into a flat list. A chunk without
 * explicit texts to embed falls back to its {@link Chunk#getContent()}.
 *
 * <p>校验（{@code chunkKey} 必须为 Chunk 列表）由 {@link #validate(Map)} 完成，
 * 转换（提取待嵌入文本）由 {@link #resolve(Map)} 完成。</p>
 */
public class ChunkTextInputResolver implements InputResolver {

    private final String chunkKey;

    public ChunkTextInputResolver(String chunkKey) {
        this.chunkKey = chunkKey;
    }

    @Override
    public void validate(Map<String, Object> context) {
        Object value = context.get(chunkKey);
        if (!(value instanceof List<?> list)) {
            throw new ResolveInputException("embedding", chunkKey, "No chunk list found");
        }
        for (Object element : list) {
            if (!(element instanceof Chunk)) {
                throw new ResolveInputException("embedding", chunkKey,
                        "Expected Chunk element, got: " + (element == null ? "null" : element.getClass().getSimpleName()));
            }
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> resolve(Map<String, Object> context) throws ResolveInputException {
        List<Chunk> list = (List<Chunk>) context.get(chunkKey);

        List<String> texts = new ArrayList<>();
        for (Chunk chunk : list) {
            List<TextToEmbed> items = chunk.getTextsToEmbed();
            if (items == null || items.isEmpty()) {
                texts.add(chunk.getContent());
            } else {
                for (TextToEmbed item : items) {
                    texts.add(item.getText());
                }
            }
        }

        Map<String, Object> input = new HashMap<>();
        input.put(AbstractIngestEmbeddingStep.TEXTS_KEY, texts);
        input.put(AbstractIngestEmbeddingStep.CHUNKS_KEY, list);
        return input;
    }
}
