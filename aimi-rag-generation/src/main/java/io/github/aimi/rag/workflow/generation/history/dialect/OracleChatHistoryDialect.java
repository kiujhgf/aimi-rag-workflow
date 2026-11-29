package io.github.aimi.rag.workflow.generation.history.dialect;

public class OracleChatHistoryDialect extends AbstractChatHistoryDialect {

    public OracleChatHistoryDialect() {
        super("VARCHAR2", "CLOB", "TIMESTAMP", "NUMBER(10)", false, false);
    }
}
