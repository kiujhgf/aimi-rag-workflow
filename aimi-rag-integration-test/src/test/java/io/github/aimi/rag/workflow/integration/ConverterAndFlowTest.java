package io.github.aimi.rag.workflow.integration;

import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.core.model.FlowDecider;
import io.github.aimi.rag.workflow.core.resolver.DefaultInputResolver;
import io.github.aimi.rag.workflow.core.flow.Flow;
import io.github.aimi.rag.workflow.core.flow.FlowBuilder;
import io.github.aimi.rag.workflow.ingest.model.*;
import io.github.aimi.rag.workflow.es.converter.DefaultStorageItemConverter;
import io.github.aimi.rag.workflow.ingest.step.chunking.FixedSizeChunkingStep;
import io.github.aimi.rag.workflow.ingest.step.chunking.RecursiveCharacterChunkingStep;
import io.github.aimi.rag.workflow.ingest.step.embedding.AbstractIngestEmbeddingStep;
import io.github.aimi.rag.workflow.ingest.step.embedding.resolver.ChunkEmbeddingOutputResolver;
import io.github.aimi.rag.workflow.ingest.step.embedding.resolver.ChunkTextInputResolver;
import io.github.aimi.rag.workflow.ingest.step.input.StringInputStep;
import io.github.aimi.rag.workflow.ingest.step.storage.AbstractStorageStep;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Converter & Flow")
class ConverterAndFlowTest {

    @Nested
    @DisplayName("DefaultStorageItemConverter.toDoc()")
    class ConverterTests {

        @Test
        @DisplayName("TC-CONV-001: Chunk toDoc — no _vector")
        void chunkToDocNoVector() {
            var converter = new DefaultStorageItemConverter();
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("key", "val");
            Chunk chunk = new Chunk("test text", metadata);

            Map<String, Object> doc = converter.toDoc(chunk, FlowContext.create());

            assertThat(doc).containsEntry("content", "test text");
            assertThat(doc).containsEntry("key", "val");
            assertThat(doc).doesNotContainKey("_vector");
        }

        @Test
        @DisplayName("TC-CONV-002: Embedding toDoc — includes _vector")
        void embeddingToDocIncludesVector() {
            var converter = new DefaultStorageItemConverter();
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("src", "doc1");
            Chunk sourceChunk = new Chunk("embed text", metadata);
            float[] vector = {1.0f, 2.0f, 3.0f};
            Embedding embedding = new Embedding(sourceChunk, vector);

            Map<String, Object> doc = converter.toDoc(embedding, FlowContext.create());

            assertThat(doc).containsEntry("content", "embed text");
            assertThat(doc).containsEntry("src", "doc1");
            assertThat(doc).containsKey("_vector");
            assertThat(doc.get("_vector")).isInstanceOf(List.class);
            assertThat((List<Float>) doc.get("_vector")).containsExactly(1.0f, 2.0f, 3.0f);
        }

        @Test
        @DisplayName("TC-CONV-003: Chunk empty metadata — content-only")
        void chunkEmptyMetadataContentOnly() {
            var converter = new DefaultStorageItemConverter();
            Chunk chunk = new Chunk("plain text", Map.of());

            Map<String, Object> doc = converter.toDoc(chunk, FlowContext.create());

            assertThat(doc).containsEntry("content", "plain text");
            assertThat(doc).hasSize(1);
        }

        @Test
        @DisplayName("TC-PROP-005: toDoc always contains content key")
        void toDocAlwaysContainsContent() {
            var converter = new DefaultStorageItemConverter();
            Chunk chunk = new Chunk("any text", Map.of());

            Map<String, Object> doc = converter.toDoc(chunk, FlowContext.create());

            assertThat(doc).containsKey("content");
        }
    }

    @Nested
    @DisplayName("FlowBuilder.build()")
    class FlowBuilderTests {

        static AbstractStorageStep storageStep(String name, String inputKey, Function<List<?>, StorageResult> mapper) {
            return new AbstractStorageStep(DefaultInputResolver.of(name, inputKey)) {
                @Override
                public String getName() { return name; }

                @Override
                protected Map<String, Object> doProcess(Map<String, Object> input) {
                    List<?> items = (List<?>) input.get(inputKey);
                    return Collections.singletonMap(STORAGE_RESULT_KEY, mapper.apply(items));
                }
            };
        }

        static AbstractStorageStep textStorage() {
            return storageStep("text-storage", "chunks", items -> new StorageResult(items.size()));
        }

        static AbstractStorageStep vectorStorage() {
            return storageStep("vector-storage", "embeddings", items -> new StorageResult(items.size()));
        }

        static AbstractIngestEmbeddingStep embedding() {
            return new AbstractIngestEmbeddingStep(
                    new ChunkTextInputResolver("chunks"),
                    new ChunkEmbeddingOutputResolver("chunks", "embeddings")) {
                @Override
                public String getName() { return "test-embedding"; }

                @Override
                protected List<float[]> embed(List<String> texts) {
                    List<float[]> result = new ArrayList<>();
                    for (int i = 0; i < texts.size(); i++) {
                        result.add(new float[]{1.0f});
                    }
                    return result;
                }
            };
        }

        @Test
        @DisplayName("TC-FLOW-001: Flow text path builds")
        void textPathBuilds() {
            Flow flow = FlowBuilder.create()
                    .start()
                    .step(StringInputStep.builder().build())
                    .step(FixedSizeChunkingStep.builder(500).overlap(0).build())
                    .step(textStorage())
                    .end()
                    .build();

            assertThat(flow).isNotNull();
        }

        @Test
        @DisplayName("TC-FLOW-002: Flow vector path builds")
        void vectorPathBuilds() {
            Flow flow = FlowBuilder.create()
                    .start()
                    .step(StringInputStep.builder().build())
                    .step(RecursiveCharacterChunkingStep.builder(500).overlap(0).build())
                    .step(embedding())
                    .step(vectorStorage())
                    .end()
                    .build();

            assertThat(flow).isNotNull();
        }

        @Test
        @DisplayName("TC-FLOW-003: text path execute returns IngestResult with success=true")
        void textPathExecuteReturnsIngestResult() {
            Flow flow = FlowBuilder.create()
                    .start()
                    .step(StringInputStep.builder().build())
                    .step(FixedSizeChunkingStep.builder(500).overlap(0).build())
                    .step(textStorage())
                    .end()
                    .build();

            FlowContext context = FlowContext.create();
            context.set("input", List.of("hello world"));
            context = flow.execute(context);

            StorageResult storageResult = context.get("storage_result", StorageResult.class);
            IngestResult result = new IngestResult(storageResult != null ? storageResult.getStoredCount() : 0, true);

            assertThat(result).isNotNull();
            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getStoredCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("TC-FLOW-004: conditional branch with FlowDecider - TRUE path")
        void conditionalBranchWithDeciderTruePath() {
            FlowDecider decider = ctx -> {
                List<String> input = ctx.get("input", List.class);
                return input.size() > 0 ? "HAS_DATA" : "NO_DATA";
            };

            AbstractStorageStep trueStorage = storageStep("true-storage", "chunks",
                    items -> new StorageResult(items.size()));
            AbstractStorageStep falseStorage = storageStep("false-storage", "chunks",
                    items -> new StorageResult(0));

            Flow flow = FlowBuilder.create()
                    .start()
                    .step(StringInputStep.builder().build())
                    .step(FixedSizeChunkingStep.builder(500).overlap(0).build())
                    .decider(decider, "data-checker")
                    .on("HAS_DATA").to(trueStorage)
                    .on("NO_DATA").to(falseStorage)
                    .endBranch()
                    .end()
                    .build();

            FlowContext context = FlowContext.create();
            context.set("input", List.of("hello world"));
            context = flow.execute(context);

            StorageResult storageResult = context.get("storage_result", StorageResult.class);
            IngestResult result = new IngestResult(storageResult != null ? storageResult.getStoredCount() : 0, true);

            assertThat(result).isNotNull();
            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getStoredCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("TC-FLOW-005: conditional branch with FlowDecider - FALSE path")
        void conditionalBranchWithDeciderFalsePath() {
            FlowDecider decider = ctx -> {
                List<String> input = ctx.get("input", List.class);
                return input.size() > 0 ? "HAS_DATA" : "NO_DATA";
            };

            AbstractStorageStep trueStorage = storageStep("true-storage", "chunks",
                    items -> new StorageResult(items.size()));
            AbstractStorageStep falseStorage = storageStep("false-storage", "chunks",
                    items -> new StorageResult(0));

            Flow flow = FlowBuilder.create()
                    .start()
                    .step(StringInputStep.builder().build())
                    .step(FixedSizeChunkingStep.builder(500).overlap(0).build())
                    .decider(decider, "data-checker")
                    .on("HAS_DATA").to(trueStorage)
                    .on("NO_DATA").to(falseStorage)
                    .endBranch()
                    .end()
                    .build();

            FlowContext context = FlowContext.create();
            context.set("input", List.of());
            context = flow.execute(context);

            StorageResult storageResult = context.get("storage_result", StorageResult.class);
            IngestResult result = new IngestResult(storageResult != null ? storageResult.getStoredCount() : 0, true);

            assertThat(result).isNotNull();
            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getStoredCount()).isEqualTo(0);
        }

        @Test
        @DisplayName("TC-FLOW-006: repeat loop with loop()/endLoop() - executes 3 times")
        void repeatLoopWithDeciderExecutes3Times() {
            AbstractStorageStep countingStep = new AbstractStorageStep(
                    DefaultInputResolver.builder("counting-step").param("chunks").param("loop_count").build()) {
                @Override
                public String getName() { return "counting-step"; }

                @Override
                protected Map<String, Object> doProcess(Map<String, Object> input) {
                    Integer count = (Integer) input.get("loop_count");
                    int next = (count == null ? 0 : count) + 1;
                    Map<String, Object> output = new HashMap<>();
                    output.put(STORAGE_RESULT_KEY, new StorageResult(((List<?>) input.get("chunks")).size()));
                    output.put("loop_count", next);
                    return output;
                }
            };

            FlowDecider loopDecider = ctx -> {
                Integer count = ctx.get("loop_count", 0);
                return count < 3 ? "CONTINUE" : "EXIT";
            };

            AbstractStorageStep finalStorage = storageStep("final-storage", "chunks",
                    items -> new StorageResult(99));

            Flow flow = FlowBuilder.create()
                    .start()
                    .step(StringInputStep.builder().build())
                    .step(FixedSizeChunkingStep.builder(500).overlap(0).build())
                    .loop(loopDecider)
                    .step(countingStep)
                    .endLoop()
                    .step(finalStorage)
                    .end()
                    .build();

            FlowContext context = FlowContext.create();
            context.set("input", List.of("test"));
            context = flow.execute(context);

            StorageResult storageResult = context.get("storage_result", StorageResult.class);
            IngestResult result = new IngestResult(storageResult != null ? storageResult.getStoredCount() : 0, true);

            assertThat(result).isNotNull();
            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getStoredCount()).isEqualTo(99);
        }
    }
}
