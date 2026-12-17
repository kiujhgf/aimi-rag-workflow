package io.github.aimi.rag.workflow.generation.step;

import io.github.aimi.rag.workflow.core.model.FlowCategory;
import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.core.model.StepType;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.definition.ToolDefinition;

import static org.junit.jupiter.api.Assertions.*;

class AbstractToolStepTest {

    private static final ToolDefinition DEF = ToolDefinition.builder()
            .name("echo")
            .description("echo 工具")
            .inputSchema("{\"type\":\"object\"}")
            .build();

    private static class EchoTool extends AbstractToolStep {
        EchoTool() {
            super(DEF);
        }

        @Override
        protected String executeTool(String toolInput, ToolContext toolContext) {
            return "echo:" + toolInput;
        }
    }

    @Test
    void shouldExposeToolDefinition() {
        EchoTool tool = new EchoTool();
        assertEquals("echo", tool.getToolDefinition().name());
        assertEquals("echo 工具", tool.getToolDefinition().description());
    }

    @Test
    void shouldCallAsToolCallback() {
        EchoTool tool = new EchoTool();
        assertEquals("echo:{\"x\":1}", tool.call("{\"x\":1}"));
    }

    @Test
    void shouldExecuteAsStep() throws Exception {
        EchoTool tool = new EchoTool();
        FlowContext context = FlowContext.create().set("tool_args", "{\"x\":1}");
        tool.process(context);
        assertEquals("echo:{\"x\":1}", context.get("tool_result", String.class));
    }

    @Test
    void shouldExposeToolMetadata() {
        EchoTool tool = new EchoTool();
        assertEquals("echo", tool.getName());
        assertEquals(StepType.TOOL, tool.getType());
        assertEquals(FlowCategory.QUERY, tool.getCategory());
    }
}
