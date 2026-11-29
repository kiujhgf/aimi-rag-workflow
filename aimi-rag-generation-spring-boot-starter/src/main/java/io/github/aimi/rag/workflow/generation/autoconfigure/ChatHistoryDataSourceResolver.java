package io.github.aimi.rag.workflow.generation.autoconfigure;

import org.springframework.context.ApplicationContext;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;

/**
 * Resolves the DataSource used by the chat history auto-configuration, following
 * the same rules as {@link ChatHistoryDataSourceCondition}.
 */
final class ChatHistoryDataSourceResolver {

    private ChatHistoryDataSourceResolver() {
    }

    static DataSource resolve(ApplicationContext context, ChatHistoryProperties properties) {
        String beanName = properties.getDataSourceBeanName();
        if (StringUtils.hasText(beanName)) {
            return context.getBean(beanName, DataSource.class);
        }

        DataSource dataSource = context.getBeanProvider(DataSource.class).getIfUnique();
        if (dataSource == null) {
            throw new IllegalStateException("No unique DataSource found; configure "
                    + "aimi.rag.generation.chat-history.data-source-bean-name "
                    + "or mark one DataSource as @Primary");
        }
        return dataSource;
    }
}
