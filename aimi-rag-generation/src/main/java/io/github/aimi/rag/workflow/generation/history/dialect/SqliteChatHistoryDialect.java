package io.github.aimi.rag.workflow.generation.history.dialect;

public class SqliteChatHistoryDialect extends AbstractChatHistoryDialect {

    public SqliteChatHistoryDialect() {
        super("VARCHAR", "TEXT", "TEXT", "INTEGER", true, true);
    }
}
