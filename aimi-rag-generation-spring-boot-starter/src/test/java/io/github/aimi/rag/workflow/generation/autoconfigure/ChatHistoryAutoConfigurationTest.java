package io.github.aimi.rag.workflow.generation.autoconfigure;

import io.github.aimi.rag.workflow.generation.advisor.ChatHistoryRecordingAdvisor;
import io.github.aimi.rag.workflow.generation.history.ChatCompressionUsageRepository;
import io.github.aimi.rag.workflow.generation.history.ChatHistorySchemaInitializer;
import io.github.aimi.rag.workflow.generation.history.ChatMessageRepository;
import io.github.aimi.rag.workflow.generation.history.ChatTurnUsageRepository;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ChatHistoryAutoConfigurationTest {

    private static ApplicationContextRunner runner(DataSource dataSource) {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ChatHistoryAutoConfiguration.class))
                .withBean("dataSource", DataSource.class, () -> dataSource);
    }

    private static JdbcDataSource newDataSource() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        return dataSource;
    }

    private static int historyTableCount(DataSource dataSource) {
        return new JdbcTemplate(dataSource).queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES "
                        + "WHERE TABLE_NAME IN ('CHAT_MESSAGE', 'CHAT_TURN_USAGE', 'CHAT_COMPRESSION_USAGE')",
                Integer.class);
    }

    @Test
    void shouldProvideHistoryBeansAndCreateSchema() {
        JdbcDataSource dataSource = newDataSource();

        runner(dataSource).run(context -> {
            assertThat(context).hasSingleBean(ChatMessageRepository.class);
            assertThat(context).hasSingleBean(ChatTurnUsageRepository.class);
            assertThat(context).hasSingleBean(ChatCompressionUsageRepository.class);
            assertThat(context).hasSingleBean(ChatHistoryRecordingAdvisor.class);
            assertThat(context).hasSingleBean(ChatHistorySchemaInitializer.class);
            assertThat(historyTableCount(dataSource)).isEqualTo(3);
        });
    }

    @Test
    void shouldSkipBeansWhenNoDataSource() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ChatHistoryAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).doesNotHaveBean(ChatMessageRepository.class);
                    assertThat(context).doesNotHaveBean(ChatHistoryRecordingAdvisor.class);
                    assertThat(context).doesNotHaveBean(ChatHistorySchemaInitializer.class);
                });
    }

    @Test
    void shouldDisableWhenPropertyIsFalse() {
        JdbcDataSource dataSource = newDataSource();

        runner(dataSource)
                .withPropertyValues("aimi.rag.generation.chat-history.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(ChatMessageRepository.class);
                    assertThat(context).doesNotHaveBean(ChatHistoryRecordingAdvisor.class);
                    assertThat(context).doesNotHaveBean(ChatHistorySchemaInitializer.class);
                });
    }

    @Test
    void shouldSkipSchemaWhenInitializeSchemaIsFalse() {
        JdbcDataSource dataSource = newDataSource();

        runner(dataSource)
                .withPropertyValues("aimi.rag.generation.chat-history.initialize-schema=false")
                .run(context -> {
                    assertThat(context).hasSingleBean(ChatHistorySchemaInitializer.class);
                    assertThat(historyTableCount(dataSource)).isZero();
                });
    }
}
