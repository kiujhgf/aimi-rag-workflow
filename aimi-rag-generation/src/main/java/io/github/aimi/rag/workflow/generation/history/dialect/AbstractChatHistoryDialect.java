package io.github.aimi.rag.workflow.generation.history.dialect;

import java.util.List;

/**
 * Base implementation that renders the three chat history tables and their
 * indexes from a small set of dialect-specific SQL type names.
 */
abstract class AbstractChatHistoryDialect implements ChatHistoryDialect {

    private final String varcharType;
    private final String textType;
    private final String timestampType;
    private final String intType;
    private final String createTablePrefix;
    private final String createIndexPrefix;

    AbstractChatHistoryDialect(String varcharType, String textType, String timestampType,
                               String intType, boolean createTableIfNotExists,
                               boolean createIndexIfNotExists) {
        this.varcharType = varcharType;
        this.textType = textType;
        this.timestampType = timestampType;
        this.intType = intType;
        this.createTablePrefix = createTableIfNotExists ? "IF NOT EXISTS " : "";
        this.createIndexPrefix = createIndexIfNotExists ? "IF NOT EXISTS " : "";
    }

    @Override
    public List<String> getSchemaStatements() {
        return List.of(
                createChatMessageTable(),
                createUniqueIndex("uk_chat_message_conv_turn_idx", "chat_message",
                        "conversation_id, turn_sequence, message_index"),
                createIndex("idx_chat_message_conversation", "chat_message", "conversation_id"),
                createChatTurnUsageTable(),
                createUniqueIndex("uk_chat_turn_usage_conv_turn", "chat_turn_usage",
                        "conversation_id, turn_sequence"),
                createIndex("idx_chat_turn_usage_execution", "chat_turn_usage", "execution_id"),
                createChatCompressionUsageTable(),
                createIndex("idx_chat_compression_usage_conversation", "chat_compression_usage",
                        "conversation_id"));
    }

    private String createChatMessageTable() {
        return ("""
                CREATE TABLE %schat_message (
                    id %s(64) PRIMARY KEY,
                    conversation_id %s(128) NOT NULL,
                    turn_sequence %s NOT NULL,
                    message_index %s NOT NULL,
                    message_role %s(16) NOT NULL,
                    content %s,
                    created_time %s NOT NULL
                )
                """.formatted(createTablePrefix, varcharType, varcharType, intType, intType,
                varcharType, textType, timestampType)).strip();
    }

    private String createChatTurnUsageTable() {
        return ("""
                CREATE TABLE %schat_turn_usage (
                    id %s(64) PRIMARY KEY,
                    conversation_id %s(128) NOT NULL,
                    turn_sequence %s NOT NULL,
                    model %s(128),
                    execution_id %s(64),
                    status %s(32) NOT NULL,
                    error_message %s,
                    prompt_tokens %s,
                    completion_tokens %s,
                    total_tokens %s,
                    start_time %s NOT NULL,
                    end_time %s
                )
                """.formatted(createTablePrefix, varcharType, varcharType, intType, varcharType,
                varcharType, varcharType, textType, intType, intType, intType,
                timestampType, timestampType)).strip();
    }

    private String createChatCompressionUsageTable() {
        return ("""
                CREATE TABLE %schat_compression_usage (
                    id %s(64) PRIMARY KEY,
                    conversation_id %s(128) NOT NULL,
                    status %s(32) NOT NULL,
                    error_message %s,
                    compressed_message_count %s,
                    prompt_tokens %s,
                    completion_tokens %s,
                    total_tokens %s,
                    start_time %s NOT NULL,
                    end_time %s
                )
                """.formatted(createTablePrefix, varcharType, varcharType, varcharType, textType,
                intType, intType, intType, intType, timestampType, timestampType)).strip();
    }

    private String createUniqueIndex(String name, String table, String columns) {
        return "CREATE UNIQUE INDEX " + createIndexPrefix + name + " ON " + table + " (" + columns + ")";
    }

    private String createIndex(String name, String table, String columns) {
        return "CREATE INDEX " + createIndexPrefix + name + " ON " + table + " (" + columns + ")";
    }
}
