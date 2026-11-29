package io.github.aimi.rag.workflow.generation.history.dialect;

public class MysqlChatHistoryDialect extends AbstractChatHistoryDialect {

    public MysqlChatHistoryDialect() {
        super("VARCHAR", "TEXT", "DATETIME", "INT", true, false);
    }
}
