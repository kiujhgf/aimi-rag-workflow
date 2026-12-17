package io.github.aimi.rag.workflow.generation.step;

import io.github.aimi.rag.workflow.core.exception.ResolveInputException;
import io.github.aimi.rag.workflow.core.resolver.InputResolver;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 面向 prompt 占位符填充的输入解析器：只提取 prompt 模板中声明的占位符 key 与显式声明的
 * 固定 key，返回最小输入 Map，避免把整个 context 暴露给生成步骤。
 *
 * <p>与全量复制（{@code context -> new HashMap<>(context)}）相比，本解析器让生成步骤的
 * 输入面收敛到「prompt 实际引用的字段 + 固定元数据字段」，杜绝无关字段的误读。</p>
 */
public final class PromptInputResolver implements InputResolver {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z_][A-Za-z0-9_]*)}");

    private final Set<String> keys;

    private PromptInputResolver(Set<String> keys) {
        this.keys = keys;
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    public Map<String, Object> resolve(Map<String, Object> context) throws ResolveInputException {
        Map<String, Object> input = new HashMap<>();
        for (String key : keys) {
            input.put(key, context.get(key));
        }
        return input;
    }

    @Override
    public void validate(Map<String, Object> context) {
        // prompt 输入按占位符动态取值，不做字段级校验
    }

    public static final class Builder {

        private final Set<String> keys = new LinkedHashSet<>();

        /** 声明一个固定 key（如 conversation_id、execution_id、messages）。 */
        public Builder key(String key) {
            keys.add(key);
            return this;
        }

        /** 从 prompt 模板解析并声明其中出现的占位符 key。 */
        public Builder prompt(String prompt) {
            if (prompt != null) {
                Matcher matcher = PLACEHOLDER.matcher(prompt);
                while (matcher.find()) {
                    keys.add(matcher.group(1));
                }
            }
            return this;
        }

        public PromptInputResolver build() {
            return new PromptInputResolver(Collections.unmodifiableSet(new LinkedHashSet<>(keys)));
        }
    }
}
