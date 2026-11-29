package io.github.aimi.rag.workflow.generation.history.dialect;

public class PostgresChatHistoryDialect extends AbstractChatHistoryDialect {

    public PostgresChatHistoryDialect() {
        super("VARCHAR", "TEXT", "TIMESTAMP", "INT", true, true);
    }
}
