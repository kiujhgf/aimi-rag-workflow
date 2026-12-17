package io.github.aimi.rag.workflow.core.resolver;

import io.github.aimi.rag.workflow.core.model.FlowContext;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 默认输出解析器：把 {@code doProcess} 的输出 Map 写回 context。
 *
 * <p>支持两种模式：</p>
 * <ul>
 *     <li>{@link #identity()}：输出 Map 原样写回（输出 key 即 context key）；</li>
 *     <li>{@link #builder()}：按 {@code outputKey -> contextKey} 映射写回。</li>
 * </ul>
 *
 * <p>值为 null 的项不写回（{@link FlowContext} 基于 ConcurrentHashMap，不允许 null）。</p>
 */
public class DefaultOutputResolver implements OutputResolver {

    private final Map<String, String> keyMapping;
    private final boolean identity;

    private DefaultOutputResolver(Map<String, String> keyMapping, boolean identity) {
        this.keyMapping = keyMapping;
        this.identity = identity;
    }

    /** 输出 Map 原样写回 context。 */
    public static DefaultOutputResolver identity() {
        return new DefaultOutputResolver(Collections.emptyMap(), true);
    }

    /** 单个 {@code outputKey -> contextKey} 映射。 */
    public static DefaultOutputResolver of(String outputKey, String contextKey) {
        return builder().map(outputKey, contextKey).build();
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    public void resolve(Map<String, Object> outputs, FlowContext context) {
        if (identity) {
            outputs.forEach((key, value) -> setIfNotNull(context, key, value));
            return;
        }
        keyMapping.forEach((outputKey, contextKey) ->
                setIfNotNull(context, contextKey, outputs.get(outputKey)));
    }

    private static void setIfNotNull(FlowContext context, String key, Object value) {
        if (value != null) {
            context.set(key, value);
        }
    }

    public static class Builder {

        private final Map<String, String> keyMapping = new LinkedHashMap<>();

        private Builder() {
        }

        /** {@code outputKey -> contextKey} 映射。 */
        public Builder map(String outputKey, String contextKey) {
            keyMapping.put(outputKey, contextKey);
            return this;
        }

        public DefaultOutputResolver build() {
            return new DefaultOutputResolver(
                    Collections.unmodifiableMap(new LinkedHashMap<>(keyMapping)), false);
        }
    }

    @Override
    public String toString() {
        return identity ? "DefaultOutputResolver{identity}" : "DefaultOutputResolver{mapping=" + keyMapping + "}";
    }
}
