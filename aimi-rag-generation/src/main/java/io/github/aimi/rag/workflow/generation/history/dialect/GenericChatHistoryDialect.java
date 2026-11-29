package io.github.aimi.rag.workflow.generation.history.dialect;

public class GenericChatHistoryDialect extends AbstractChatHistoryDialect {

    public GenericChatHistoryDialect() {
        super("VARCHAR", "TEXT", "TIMESTAMP", "INT", true, true);
    }
}
