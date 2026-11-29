package io.github.aimi.rag.workflow.generation.history;

import io.github.aimi.rag.workflow.generation.history.dialect.ChatHistoryDialect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.Objects;

/**
 * Creates the {@code chat_message}, {@code chat_turn_usage} and
 * {@code chat_compression_usage} tables (and their indexes) on startup, using
 * {@link JdbcTemplate}. DDL is rendered by a {@link ChatHistoryDialect} so the
 * SQL type names adapt to the target database. Statements are idempotent where
 * the database supports it, and failures are logged rather than propagated, so
 * schema creation never blocks the main flow.
 */
public class ChatHistorySchemaInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger(ChatHistorySchemaInitializer.class);

    private final JdbcTemplate jdbcTemplate;
    private final ChatHistoryDialect dialect;

    public ChatHistorySchemaInitializer(DataSource dataSource) {
        this(dataSource, null);
    }

    public ChatHistorySchemaInitializer(DataSource dataSource, ChatHistoryDialect dialect) {
        this.jdbcTemplate = new JdbcTemplate(
                Objects.requireNonNull(dataSource, "dataSource must not be null"));
        this.dialect = dialect == null ? ChatHistoryDialect.from(dataSource) : dialect;
    }

    public void initialize() {
        for (String statement : dialect.getSchemaStatements()) {
            try {
                jdbcTemplate.execute(statement.strip());
            } catch (RuntimeException e) {
                LOGGER.warn("Failed to execute chat history schema statement; continuing: {}", statement, e);
            }
        }
    }
}
