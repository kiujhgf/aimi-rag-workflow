package io.github.aimi.rag.workflow.core.resolver;

import io.github.aimi.rag.workflow.core.model.FlowContext;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DefaultOutputResolverTest {

    @Test
    void shouldMapSingleKey() {
        DefaultOutputResolver resolver = DefaultOutputResolver.of("result", "retrieval_result");
        FlowContext context = FlowContext.create();

        resolver.resolve(Map.of("result", "v"), context);

        assertEquals("v", context.get("retrieval_result"));
        assertFalse(context.contains("result"));
    }

    @Test
    void shouldMapMultipleKeys() {
        DefaultOutputResolver resolver = DefaultOutputResolver.builder()
                .map("messages", "messages")
                .map("answer", "answer")
                .build();
        FlowContext context = FlowContext.create();

        resolver.resolve(Map.of("messages", "m", "answer", "a"), context);

        assertEquals("m", context.get("messages"));
        assertEquals("a", context.get("answer"));
    }

    @Test
    void shouldWriteBackIdentity() {
        DefaultOutputResolver resolver = DefaultOutputResolver.identity();
        FlowContext context = FlowContext.create();

        resolver.resolve(Map.of("a", 1, "b", 2), context);

        assertEquals(1, (Object) context.get("a"));
        assertEquals(2, (Object) context.get("b"));
    }

    @Test
    void shouldSkipNullValues() {
        DefaultOutputResolver resolver = DefaultOutputResolver.identity();
        FlowContext context = FlowContext.create();

        resolver.resolve(Map.of("present", "v"), context);
        resolver.resolve(java.util.Collections.singletonMap("missing", null), context);

        assertFalse(context.contains("missing"));
    }
}
