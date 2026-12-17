package io.github.aimi.rag.workflow.core.resolver;

import io.github.aimi.rag.workflow.core.exception.ResolveInputException;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DefaultInputResolverTest {

    @Test
    void shouldCopyOnlyDeclaredKeys() {
        DefaultInputResolver resolver = DefaultInputResolver.of("test", "query_vector", "query_text");
        Map<String, Object> context = new HashMap<>();
        context.put("query_vector", new float[]{1.0f});
        context.put("query_text", "hello");
        context.put("unrelated", "ignored");

        Map<String, Object> input = resolver.resolve(context);

        assertTrue(input.containsKey("query_vector"));
        assertTrue(input.containsKey("query_text"));
        assertFalse(input.containsKey("unrelated"));
    }

    @Test
    void shouldReturnNewMapWithoutModifyingContext() {
        DefaultInputResolver resolver = DefaultInputResolver.of("test", "key");
        Map<String, Object> context = new HashMap<>();
        context.put("key", "value");

        Map<String, Object> input = resolver.resolve(context);

        assertNotSame(context, input);
        input.put("extra", "x");
        assertFalse(context.containsKey("extra"));
    }

    @Test
    void shouldApplyDefaultValue() {
        DefaultInputResolver resolver = DefaultInputResolver.builder("test")
                .param("key")
                .defaultValue("key", "fallback")
                .build();

        Map<String, Object> input = resolver.resolve(Map.of());

        assertEquals("fallback", input.get("key"));
    }

    @Test
    void shouldThrowWhenRequiredKeyMissing() {
        DefaultInputResolver resolver = DefaultInputResolver.builder("test")
                .param("key", true)
                .build();

        ResolveInputException ex = assertThrows(ResolveInputException.class,
                () -> resolver.validate(Map.of()));
        assertEquals("key", ex.getInputKey());
    }

    @Test
    void shouldPassWhenTypeMatches() {
        DefaultInputResolver resolver = DefaultInputResolver.builder("test")
                .param("query_text", String.class)
                .build();

        Map<String, Object> input = resolver.resolve(Map.of("query_text", "hello"));

        assertEquals("hello", input.get("query_text"));
    }

    @Test
    void shouldThrowWhenTypeMismatches() {
        DefaultInputResolver resolver = DefaultInputResolver.builder("test")
                .param("query_vector", float[].class)
                .build();

        ResolveInputException ex = assertThrows(ResolveInputException.class,
                () -> resolver.validate(Map.of("query_vector", "not-an-array")));
        assertEquals("query_vector", ex.getInputKey());
        assertTrue(ex.getMessage().contains("type mismatch"));
    }

    @Test
    void shouldSkipTypeCheckWhenValueNull() {
        DefaultInputResolver resolver = DefaultInputResolver.builder("test")
                .param("optional", String.class)
                .build();

        Map<String, Object> input = resolver.resolve(Map.of());

        assertNull(input.get("optional"));
    }

    @Test
    void shouldMapContextKeyToInputKey() {
        DefaultInputResolver resolver = DefaultInputResolver.builder("test")
                .param("context_key", "input_key")
                .build();

        Map<String, Object> input = resolver.resolve(Map.of("context_key", "v"));

        assertEquals("v", input.get("input_key"));
    }

    @Test
    void shouldDeclareParamWithTypeAndRequired() {
        DefaultInputResolver resolver = DefaultInputResolver.builder("test")
                .param("ctx_name", "name", String.class, true)
                .build();

        Map<String, Object> input = resolver.resolve(Map.of("ctx_name", "alice"));
        assertEquals("alice", input.get("name"));

        assertThrows(ResolveInputException.class, () -> resolver.validate(Map.of()));
    }

    @Test
    void shouldPickFirstAvailableKey() {
        DefaultInputResolver resolver = DefaultInputResolver.first("test", "items", "embeddings", "chunks");

        Map<String, Object> input = resolver.resolve(Map.of("chunks", List.of("c")));

        assertEquals(List.of("c"), input.get("items"));
    }

    @Test
    void shouldThrowWhenNoFirstKeyAvailable() {
        DefaultInputResolver resolver = DefaultInputResolver.first("test", "items", "embeddings", "chunks");

        assertThrows(ResolveInputException.class, () -> resolver.resolve(Map.of()));
    }
}
