package io.github.aimi.rag.workflow.generation.history.dialect;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Provides the DDL statements used to create the chat history tables, adapting
 * the SQL type names to the target database.
 */
public interface ChatHistoryDialect {

    Logger LOGGER = LoggerFactory.getLogger(ChatHistoryDialect.class);

    static ChatHistoryDialect from(DataSource dataSource) {
        Objects.requireNonNull(dataSource, "dataSource must not be null");
        try (Connection connection = dataSource.getConnection()) {
            String url = connection.getMetaData().getURL();
            String normalizedUrl = url == null ? "" : url.toLowerCase(Locale.ROOT);
            if (normalizedUrl.contains("postgresql")) {
                return new PostgresChatHistoryDialect();
            }
            if (normalizedUrl.contains("mysql") || normalizedUrl.contains("mariadb")) {
                return new MysqlChatHistoryDialect();
            }
            if (normalizedUrl.contains("sqlserver")) {
                return new SqlServerChatHistoryDialect();
            }
            if (normalizedUrl.contains("h2")) {
                return new H2ChatHistoryDialect();
            }
            if (normalizedUrl.contains("oracle")) {
                return new OracleChatHistoryDialect();
            }
            if (normalizedUrl.contains("sqlite")) {
                return new SqliteChatHistoryDialect();
            }
            LOGGER.warn("Unrecognized JDBC URL '{}'; using generic chat history dialect", url);
            return new GenericChatHistoryDialect();
        } catch (SQLException e) {
            throw new IllegalStateException("Could not detect dialect from datasource", e);
        }
    }

    List<String> getSchemaStatements();
}
