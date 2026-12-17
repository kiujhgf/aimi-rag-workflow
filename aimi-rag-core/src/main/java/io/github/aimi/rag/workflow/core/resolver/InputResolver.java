package io.github.aimi.rag.workflow.core.resolver;

import io.github.aimi.rag.workflow.core.exception.ResolveInputException;

import java.util.Map;

/**
 * 输入解析器：把 context 中需要的字段复制到一个全新的 Map 作为 {@code doProcess} 的输入。
 *
 * <p>实现不得修改传入的 context，返回的 Map 应为新实例。</p>
 *
 * <p>解析分为两步：{@link #resolve(Map)} 完成字段映射与默认值，
 * {@link #validate(String, Object)} 完成字段校验。</p>
 */
public interface InputResolver {

    Map<String, Object> resolve(Map<String, Object> context) throws ResolveInputException;

    /**
     * 校验 context 中的字段。
     *
     * @param context 输入源（context 快照）
     * @throws ResolveInputException 校验不通过时抛出
     */
    void validate(Map<String, Object> context) throws ResolveInputException;
}
