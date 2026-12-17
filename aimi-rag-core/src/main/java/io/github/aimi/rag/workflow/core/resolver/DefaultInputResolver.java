package io.github.aimi.rag.workflow.core.resolver;

import io.github.aimi.rag.workflow.core.exception.ResolveInputException;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 默认输入解析器：基于 {@link StepParamMetadata} 把 context 中指定字段复制到全新 Map。
 *
 * <p>每个字段的映射关系（{@code contextKey -> inputKey}）与校验规则（必填、非空、
 * 类型）都保存在对应的 {@link StepParamMetadata} 中，解析时统一完成映射与校验。</p>
 *
 * <p>支持两种模式：</p>
 * <ul>
 *     <li>字段复制（{@link #of(String, String...)} / {@link #builder(String)}）：按 metadata
 *     复制指定字段并校验；</li>
 *     <li>首个可用（{@link #first(String, String, String...)}）：按顺序取第一个非空字段。</li>
 * </ul>
 */
public class DefaultInputResolver implements InputResolver {

    private final String stepName;
    private final Map<String, StepParamMetadata> params;
    private final String firstInputKey;
    private final String[] firstContextKeys;

    private DefaultInputResolver(String stepName,
                                 Map<String, StepParamMetadata> params,
                                 String firstInputKey,
                                 String[] firstContextKeys) {
        this.stepName = stepName;
        this.params = params;
        this.firstInputKey = firstInputKey;
        this.firstContextKeys = firstContextKeys;
    }

    /** 不复制任何字段，返回空 Map。 */
    public static DefaultInputResolver empty(String stepName) {
        return builder(stepName).build();
    }

    /** 按原 key 复制指定字段（{@code contextKey == inputKey}）。 */
    public static DefaultInputResolver of(String stepName, String... contextKeys) {
        Builder builder = builder(stepName);
        for (String key : contextKeys) {
            builder.param(key);
        }
        return builder.build();
    }

    /** 按顺序取第一个非空字段，以 {@code inputKey} 放入输入 Map；全部缺失抛异常。 */
    public static DefaultInputResolver first(String stepName, String inputKey, String... contextKeys) {
        if (contextKeys == null || contextKeys.length == 0) {
            throw new IllegalArgumentException("contextKeys must not be empty");
        }
        return new DefaultInputResolver(stepName, Collections.emptyMap(), inputKey, contextKeys.clone());
    }

    public static Builder builder(String stepName) {
        return new Builder(stepName);
    }

    @Override
    public Map<String, Object> resolve(Map<String, Object> context) throws ResolveInputException {
        if (firstContextKeys != null) {
            return resolveFirst(context);
        }

        Map<String, Object> input = new HashMap<>();
        params.forEach((contextKey, metadata) -> {
            Object value = context.get(contextKey);
            if (value == null) {
                value = metadata.getDefaultValue();
            }
            input.put(metadata.getInputKey(), value);
        });
        return input;
    }

    @Override
    public void validate(Map<String, Object> context) {
        params.forEach((contextKey, metadata) -> {
            Object value = context.get(contextKey);
            if (value == null) {
                value = metadata.getDefaultValue();
            }
            if (value == null) {
                if (metadata.isRequired()) {
                    throw new ResolveInputException(stepName, contextKey, "missing required input");
                }
                return;
            }
            Class<?> type = metadata.getType();
            if (type != null && !type.isInstance(value)) {
                throw new ResolveInputException(stepName, contextKey,
                        "type mismatch: expected " + type.getSimpleName()
                                + " but got " + value.getClass().getSimpleName());
            }
        });
    }

    private Map<String, Object> resolveFirst(Map<String, Object> context) throws ResolveInputException {
        for (String contextKey : firstContextKeys) {
            Object value = context.get(contextKey);
            if (value != null) {
                Map<String, Object> input = new HashMap<>();
                input.put(firstInputKey, value);
                return input;
            }
        }
        throw new ResolveInputException(stepName, String.join(", ", firstContextKeys),
                "No input found in FlowContext");
    }

    public static class Builder {

        private final String stepName;
        private final Map<String, StepParamMetadata.Builder> params = new LinkedHashMap<>();

        private Builder(String stepName) {
            this.stepName = stepName;
        }

        private StepParamMetadata.Builder metadata(String contextKey) {
            return params.computeIfAbsent(contextKey, StepParamMetadata::builder);
        }

        /** 声明一个按原 key 复制的字段。 */
        public Builder param(String contextKey) {
            metadata(contextKey);
            return this;
        }

        /** 声明一个字段并重命名为 {@code inputKey}。 */
        public Builder param(String contextKey, String inputKey) {
            metadata(contextKey).inputKey(inputKey);
            return this;
        }

        /** 声明一个字段并配置期望类型。 */
        public Builder param(String contextKey, Class<?> type) {
            metadata(contextKey).type(type);
            return this;
        }

        /** 声明一个字段并标记是否必填。 */
        public Builder param(String contextKey, boolean required) {
            if (required) {
                metadata(contextKey).required();
            } else {
                metadata(contextKey);
            }
            return this;
        }

        /** 声明一个字段：映射 + 类型。 */
        public Builder param(String contextKey, String inputKey, Class<?> type) {
            metadata(contextKey).inputKey(inputKey).type(type);
            return this;
        }

        /** 声明一个字段：映射 + 必填。 */
        public Builder param(String contextKey, String inputKey, boolean required) {
            StepParamMetadata.Builder b = metadata(contextKey).inputKey(inputKey);
            if (required) {
                b.required();
            }
            return this;
        }

        /** 声明一个字段：映射 + 类型 + 必填。 */
        public Builder param(String contextKey, String inputKey, Class<?> type, boolean required) {
            StepParamMetadata.Builder b = metadata(contextKey).inputKey(inputKey).type(type);
            if (required) {
                b.required();
            }
            return this;
        }

        /** 为 {@code contextKey} 配置默认值。 */
        public Builder defaultValue(String contextKey, Object value) {
            metadata(contextKey).defaultValue(value);
            return this;
        }

        public DefaultInputResolver build() {
            Map<String, StepParamMetadata> built = new LinkedHashMap<>();
            params.forEach((contextKey, metadata) -> built.put(contextKey, metadata.build()));
            return new DefaultInputResolver(stepName, Collections.unmodifiableMap(built), null, null);
        }
    }

    @Override
    public String toString() {
        if (firstContextKeys != null) {
            return "DefaultInputResolver{first=" + Arrays.toString(firstContextKeys)
                    + " -> " + firstInputKey + "}";
        }
        return "DefaultInputResolver{params=" + params + "}";
    }
}
