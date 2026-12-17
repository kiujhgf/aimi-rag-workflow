package io.github.aimi.rag.workflow.ingest.step.chunking;

import io.github.aimi.rag.workflow.core.exception.StepExecuteException;
import io.github.aimi.rag.workflow.core.resolver.DefaultInputResolver;
import io.github.aimi.rag.workflow.core.resolver.DefaultOutputResolver;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.ingest.model.Chunk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class FixedSizeChunkingStep extends AbstractChunkingStep {

    /** 上下文中的文本列表 key。 */
    public static final String TEXTS_KEY = "texts";

    /** 输出到上下文中的分块列表 key。 */
    public static final String CHUNKS_KEY = "chunks";

    private final int chunkSize;
    private final int overlap;

    private FixedSizeChunkingStep(int chunkSize, int overlap, InputResolver inputResolver, OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
        this.chunkSize = chunkSize;
        this.overlap = overlap;
    }

    public static Builder builder(int chunkSize) {
        return new Builder(chunkSize);
    }

    @Override
    public String getName() {
        return "fixed-size-chunking";
    }

    @Override
    @SuppressWarnings("unchecked")
    protected Map<String, Object> doProcess(Map<String, Object> input) throws StepExecuteException {
        List<String> texts = (List<String>) input.get(TEXTS_KEY);
        List<Chunk> chunks = new ArrayList<>();
        for (String text : texts) {
            chunks.addAll(chunk(text));
        }
        return Collections.singletonMap(CHUNKS_KEY, chunks);
    }

    private List<Chunk> chunk(String text) {
        List<Chunk> chunks = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return chunks;
        }
        int step = chunkSize - overlap;
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + chunkSize, text.length());
            chunks.add(new Chunk(text.substring(start, end), java.util.Map.of()));
            start += step;
        }
        return chunks;
    }

    public static class Builder {
        private final int chunkSize;
        private int overlap = 0;
        private InputResolver inputResolver = DefaultInputResolver.of("fixed-size-chunking", TEXTS_KEY);
        private OutputResolver outputResolver = DefaultOutputResolver.identity();

        private Builder(int chunkSize) {
            if (chunkSize <= 0) {
                throw new IllegalArgumentException("chunkSize must be positive");
            }
            this.chunkSize = chunkSize;
        }

        public Builder overlap(int overlap) {
            if (overlap < 0 || overlap >= chunkSize) {
                throw new IllegalArgumentException("overlap must be >= 0 and < chunkSize");
            }
            this.overlap = overlap;
            return this;
        }

        public Builder inputResolver(InputResolver inputResolver) {
            this.inputResolver = inputResolver;
            return this;
        }

        public Builder outputResolver(OutputResolver outputResolver) {
            this.outputResolver = outputResolver;
            return this;
        }

        public FixedSizeChunkingStep build() {
            return new FixedSizeChunkingStep(chunkSize, overlap, inputResolver, outputResolver);
        }
    }
}
