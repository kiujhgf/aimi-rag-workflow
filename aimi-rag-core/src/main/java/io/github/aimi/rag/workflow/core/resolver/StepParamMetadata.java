package io.github.aimi.rag.workflow.core.resolver;

/**
 * 输入字段的元数据：描述一个字段从 context 到输入 Map 的映射关系及其校验规则。
 *
 * <p>由 {@link DefaultInputResolver} 维护，用于在解析阶段完成字段映射与校验：</p>
 * <ul>
 *     <li>{@link #getContextKey()} → {@link #getInputKey()}：字段映射；</li>
 *     <li>{@link #isRequired()}：必填（值为 null 时报错）；</li>
 *     <li>{@link #getType()}：值非 null 时校验运行时类型；</li>
 *     <li>{@link #getDefaultValue()}：缺失时的默认值。</li>
 * </ul>
 */
public final class StepParamMetadata {

    private final String contextKey;
    private final String inputKey;
    private final boolean required;
    private final Class<?> type;
    private final Object defaultValue;

    private StepParamMetadata(String contextKey, String inputKey, boolean required,
                              Class<?> type, Object defaultValue) {
        this.contextKey = contextKey;
        this.inputKey = inputKey;
        this.required = required;
        this.type = type;
        this.defaultValue = defaultValue;
    }

    public static Builder builder(String contextKey) {
        return new Builder(contextKey);
    }

    public String getContextKey() {
        return contextKey;
    }

    public String getInputKey() {
        return inputKey;
    }

    public boolean isRequired() {
        return required;
    }

    public Class<?> getType() {
        return type;
    }

    public Object getDefaultValue() {
        return defaultValue;
    }

    public static final class Builder {

        private final String contextKey;
        private String inputKey;
        private boolean required;
        private Class<?> type;
        private Object defaultValue;

        private Builder(String contextKey) {
            this.contextKey = contextKey;
            this.inputKey = contextKey;
        }

        /** 设置输入 Map 中的目标 key（默认与 contextKey 相同）。 */
        public Builder inputKey(String inputKey) {
            this.inputKey = inputKey;
            return this;
        }

        /** 标记为必填。 */
        public Builder required() {
            this.required = true;
            return this;
        }

        /** 设置期望类型。 */
        public Builder type(Class<?> type) {
            this.type = type;
            return this;
        }

        /** 设置默认值。 */
        public Builder defaultValue(Object defaultValue) {
            this.defaultValue = defaultValue;
            return this;
        }

        public StepParamMetadata build() {
            return new StepParamMetadata(contextKey, inputKey, required, type, defaultValue);
        }
    }
}
