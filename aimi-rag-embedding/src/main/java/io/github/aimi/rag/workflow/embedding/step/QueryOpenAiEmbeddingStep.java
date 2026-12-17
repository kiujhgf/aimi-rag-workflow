package io.github.aimi.rag.workflow.embedding.step;

import io.github.aimi.rag.workflow.core.exception.StepExecuteException;
import io.github.aimi.rag.workflow.core.resolver.DefaultInputResolver;
import io.github.aimi.rag.workflow.core.resolver.DefaultOutputResolver;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;
import io.github.aimi.rag.workflow.core.resolver.OutputResolver;
import io.github.aimi.rag.workflow.query.step.embedding.AbstractQueryEmbeddingStep;
import org.springframework.ai.embedding.EmbeddingModel;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public class QueryOpenAiEmbeddingStep extends AbstractQueryEmbeddingStep {

    private final OpenAiEmbeddingBaseStep baseStep;

    private QueryOpenAiEmbeddingStep(EmbeddingModel embeddingModel, InputResolver inputResolver, OutputResolver outputResolver) {
        super(inputResolver, outputResolver);
        this.baseStep = new OpenAiEmbeddingBaseStep(embeddingModel) {};
    }

    public static Builder builder(EmbeddingModel embeddingModel) {
        return new Builder(embeddingModel);
    }

    public static ConfigurableBuilder builder() {
        return new ConfigurableBuilder();
    }

    @Override
    public String getName() {
        return "query-open-ai-embedding";
    }

    @Override
    protected Map<String, Object> doProcess(Map<String, Object> input) throws StepExecuteException {
        String queryText = (String) input.get(QUERY_TEXT_KEY);
        List<float[]> vectors = baseStep.batchEmbed(List.of(queryText), 1);
        return Collections.singletonMap(QUERY_VECTOR_KEY, vectors.get(0));
    }

    public static class Builder {
        private final EmbeddingModel embeddingModel;
        private InputResolver inputResolver =
                DefaultInputResolver.of("query-open-ai-embedding", QUERY_TEXT_KEY);
        private OutputResolver outputResolver = DefaultOutputResolver.identity();

        private Builder(EmbeddingModel embeddingModel) {
            this.embeddingModel = embeddingModel;
        }

        public Builder inputResolver(InputResolver inputResolver) {
            this.inputResolver = inputResolver;
            return this;
        }

        public Builder outputResolver(OutputResolver outputResolver) {
            this.outputResolver = outputResolver;
            return this;
        }

        public QueryOpenAiEmbeddingStep build() {
            return new QueryOpenAiEmbeddingStep(embeddingModel, inputResolver, outputResolver);
        }
    }

    public static class ConfigurableBuilder {
        private String apiKey;
        private String baseUrl;
        private String model;
        private Integer dimensions;
        private InputResolver inputResolver =
                DefaultInputResolver.of("query-open-ai-embedding", QUERY_TEXT_KEY);
        private OutputResolver outputResolver = DefaultOutputResolver.identity();

        private ConfigurableBuilder() {}

        public ConfigurableBuilder apiKey(String apiKey) {
            this.apiKey = apiKey;
            return this;
        }

        public ConfigurableBuilder baseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
            return this;
        }

        public ConfigurableBuilder model(String model) {
            this.model = model;
            return this;
        }

        public ConfigurableBuilder dimensions(Integer dimensions) {
            this.dimensions = dimensions;
            return this;
        }

        public ConfigurableBuilder inputResolver(InputResolver inputResolver) {
            this.inputResolver = inputResolver;
            return this;
        }

        public ConfigurableBuilder outputResolver(OutputResolver outputResolver) {
            this.outputResolver = outputResolver;
            return this;
        }

        public QueryOpenAiEmbeddingStep build() {
            EmbeddingModel embeddingModel = new OpenAiEmbeddingBaseStep(null) {}.createEmbeddingModel(apiKey, baseUrl, model, dimensions);
            return new QueryOpenAiEmbeddingStep(embeddingModel, inputResolver, outputResolver);
        }
    }
}
