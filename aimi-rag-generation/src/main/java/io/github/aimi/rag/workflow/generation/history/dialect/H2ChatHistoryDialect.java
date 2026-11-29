package io.github.aimi.rag.workflow.generation.history.dialect;

public class H2ChatHistoryDialect extends AbstractChatHistoryDialect {

    public H2ChatHistoryDialect() {
        super("VARCHAR", "TEXT", "TIMESTAMP", "INT", true, true);
    }
}
