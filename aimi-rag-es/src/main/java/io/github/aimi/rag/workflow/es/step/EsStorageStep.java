package io.github.aimi.rag.workflow.es.step;

import io.github.aimi.rag.workflow.core.exception.StepExecuteException;
import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.core.resolver.DefaultInputResolver;
import io.github.aimi.rag.workflow.core.resolver.DefaultOutputResolver;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.es.client.EsClient;
import io.github.aimi.rag.workflow.es.client.IndexStrategy;
import io.github.aimi.rag.workflow.es.converter.DefaultStorageItemConverter;
import io.github.aimi.rag.workflow.es.converter.StorageItemConverter;
import io.github.aimi.rag.workflow.ingest.model.StorageItem;
import io.github.aimi.rag.workflow.ingest.model.StorageResult;
import io.github.aimi.rag.workflow.ingest.step.storage.AbstractStorageStep;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class EsStorageStep extends AbstractStorageStep {

    private static final String DEFAULT_INDEX = "aimi_rag_default";

    private final EsClient esClient;
    private final String indexName;
    private final int dims;
    private final IndexStrategy indexStrategy;
    private final StorageItemConverter converter;

    private EsStorageStep(EsClient esClient, int dims, String indexName, IndexStrategy indexStrategy,
                          StorageItemConverter converter, InputResolver inputResolver,
                          OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
        this.esClient = esClient;
        this.indexName = indexName;
        this.dims = dims;
        this.indexStrategy = indexStrategy;
        this.converter = converter;
    }

    public static Builder builder(EsClient esClient) {
        return new Builder(esClient);
    }

    @Override
    public String getName() {
        return "es-storage";
    }

    @Override
    @SuppressWarnings("unchecked")
    protected Map<String, Object> doProcess(Map<String, Object> input) throws StepExecuteException {
        List<StorageItem> items = (List<StorageItem>) input.get(ITEMS_KEY);
        try {
            // 转换器沿用 FlowContext 视图：以输入 Map 构造一个只读上下文
            FlowContext converterContext = FlowContext.from(input);
            List<Map<String, Object>> docs = new ArrayList<>();
            for (StorageItem item : items) {
                docs.add(converter.toDoc(item, converterContext));
            }
            ensureIndex();
            esClient.bulk(indexName, docs);
            return Collections.singletonMap(STORAGE_RESULT_KEY, new StorageResult(docs.size()));
        } catch (IOException e) {
            throw new StepExecuteException(getName(), "Failed to bulk index to ES", e);
        } catch (Exception e) {
            throw new StepExecuteException(getName(), e);
        }
    }

    private void ensureIndex() throws IOException {
        boolean exists = esClient.exists(indexName);

        switch (indexStrategy) {
            case CREATE_IF_NOT_EXISTS -> {
                if (!exists) {
                    esClient.createIndex(indexName, dims);
                }
            }
            case STRICT -> {
                if (!exists) {
                    throw new IllegalStateException(
                            "Index '" + indexName + "' does not exist. " +
                            "STRICT strategy requires the index to be provisioned before use.");
                }
            }
            case DROP_AND_CREATE -> {
                if (exists) {
                    esClient.deleteIndex(indexName);
                }
                esClient.createIndex(indexName, dims);
            }
            case APPEND_ONLY -> {
            }
        }
    }

    public static class Builder {
        private final EsClient esClient;
        private int dims = 0;
        private String indexName = DEFAULT_INDEX;
        private IndexStrategy indexStrategy = IndexStrategy.CREATE_IF_NOT_EXISTS;
        private StorageItemConverter converter = new DefaultStorageItemConverter();
        private InputResolver inputResolver = DefaultInputResolver.first(
                "es-storage", ITEMS_KEY, "embeddings", "chunks");
        private OutputResolver outputResolver = DefaultOutputResolver.identity();

        private Builder(EsClient esClient) {
            this.esClient = esClient;
        }

        public Builder dims(int dims) {
            this.dims = dims;
            return this;
        }

        public Builder indexName(String indexName) {
            this.indexName = indexName;
            return this;
        }

        public Builder indexStrategy(IndexStrategy indexStrategy) {
            this.indexStrategy = indexStrategy;
            return this;
        }

        public Builder converter(StorageItemConverter converter) {
            this.converter = converter;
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

        public EsStorageStep build() {
            return new EsStorageStep(esClient, dims, indexName, indexStrategy, converter, inputResolver, outputResolver);
        }
    }
}
