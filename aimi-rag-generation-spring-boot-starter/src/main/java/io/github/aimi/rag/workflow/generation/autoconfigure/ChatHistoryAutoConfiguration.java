package io.github.aimi.rag.workflow.generation.autoconfigure;

import io.github.aimi.rag.workflow.generation.advisor.ChatHistoryRecordingAdvisor;
import io.github.aimi.rag.workflow.generation.history.ChatCompressionUsageRepository;
import io.github.aimi.rag.workflow.generation.history.ChatHistorySchemaInitializer;
import io.github.aimi.rag.workflow.generation.history.ChatMessageRepository;
import io.github.aimi.rag.workflow.generation.history.ChatTurnUsageRepository;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;

/**
 * Auto-configuration that wires the aimi-rag-generation chat history
 * persistence (repositories, recording advisor, schema) into a Spring Boot
 * application.
 *
 * <p>When a usable {@link javax.sql.DataSource} is available, it provides
 * {@link ChatMessageRepository}, {@link ChatTurnUsageRepository},
 * {@link ChatCompressionUsageRepository}, {@link ChatHistoryRecordingAdvisor}
 * and {@link ChatHistorySchemaInitializer}. All beans back off when the
 * application declares its own.
 *
 * <p>Properties (prefix {@code aimi.rag.generation.chat-history}):
 * <ul>
 *   <li>{@code initialize-schema} (default {@code true}): run
 *       {@link ChatHistorySchemaInitializer#initialize()} on startup. Set to
 *       {@code false} to manage the DDL yourself; the initializer bean remains
 *       available for manual invocation.</li>
 *   <li>{@code data-source-bean-name}: name of the {@link javax.sql.DataSource}
 *       bean to use when several are present. Without it, the unique (or
 *       {@code @Primary}) DataSource is used; if several exist and none is
 *       primary, the history beans are not created.</li>
 *   <li>{@code enabled} (default {@code true}): set to {@code false} to disable
 *       this auto-configuration entirely.</li>
 * </ul>
 */
@AutoConfiguration(after = DataSourceAutoConfiguration.class)
@ConditionalOnProperty(prefix = "aimi.rag.generation.chat-history", name = "enabled",
        havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(ChatHistoryProperties.class)
public class ChatHistoryAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    @Conditional(ChatHistoryDataSourceCondition.class)
    public ChatMessageRepository chatMessageRepository(ApplicationContext applicationContext,
                                                       ChatHistoryProperties properties) {
        return new ChatMessageRepository(ChatHistoryDataSourceResolver.resolve(applicationContext, properties));
    }

    @Bean
    @ConditionalOnMissingBean
    @Conditional(ChatHistoryDataSourceCondition.class)
    public ChatTurnUsageRepository chatTurnUsageRepository(ApplicationContext applicationContext,
                                                           ChatHistoryProperties properties) {
        return new ChatTurnUsageRepository(ChatHistoryDataSourceResolver.resolve(applicationContext, properties));
    }

    @Bean
    @ConditionalOnMissingBean
    @Conditional(ChatHistoryDataSourceCondition.class)
    public ChatCompressionUsageRepository chatCompressionUsageRepository(ApplicationContext applicationContext,
                                                                         ChatHistoryProperties properties) {
        return new ChatCompressionUsageRepository(
                ChatHistoryDataSourceResolver.resolve(applicationContext, properties));
    }

    @Bean
    @ConditionalOnMissingBean
    @Conditional(ChatHistoryDataSourceCondition.class)
    public ChatHistoryRecordingAdvisor chatHistoryRecordingAdvisor(ChatMessageRepository messageRepository,
                                                                   ChatTurnUsageRepository usageRepository) {
        return ChatHistoryRecordingAdvisor.builder(messageRepository, usageRepository).build();
    }

    @Bean
    @ConditionalOnMissingBean
    @Conditional(ChatHistoryDataSourceCondition.class)
    public ChatHistorySchemaInitializer chatHistorySchemaInitializer(ApplicationContext applicationContext,
                                                                     ChatHistoryProperties properties) {
        ChatHistorySchemaInitializer initializer = new ChatHistorySchemaInitializer(
                ChatHistoryDataSourceResolver.resolve(applicationContext, properties));
        if (properties.isInitializeSchema()) {
            initializer.initialize();
        }
        return initializer;
    }
}
