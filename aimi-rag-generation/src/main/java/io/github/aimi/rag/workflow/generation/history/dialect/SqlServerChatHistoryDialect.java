package io.github.aimi.rag.workflow.generation.history.dialect;

public class SqlServerChatHistoryDialect extends AbstractChatHistoryDialect {

    public SqlServerChatHistoryDialect() {
        super("VARCHAR", "NVARCHAR(MAX)", "DATETIME2", "INT", false, false);
    }
}
