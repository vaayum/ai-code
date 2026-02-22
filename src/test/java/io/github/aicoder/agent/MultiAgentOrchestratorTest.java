package io.github.aicoder.agent;

import io.github.aicoder.agent.multi.AgentRole;
import io.github.aicoder.agent.multi.WorkItem;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for MultiAgentOrchestrator.
 * Tests focus on the work-plan parsing logic — no actual LLM calls are made.
 */
class MultiAgentOrchestratorTest {

    /**
     * Helper: invoke the private parseWorkPlan method via reflection.
     */
    @SuppressWarnings("unchecked")
    private List<WorkItem> parseWorkPlan(MultiAgentOrchestrator orc, String json) throws Exception {
        Method m = MultiAgentOrchestrator.class.getDeclaredMethod("parseWorkPlan", String.class);
        m.setAccessible(true);
        return (List<WorkItem>) m.invoke(orc, json);
    }

    private MultiAgentOrchestrator buildOrchestrator() {
        // Use a scratch path; no LLM is created during parsing tests
        Path scratch = Path.of(System.getProperty("java.io.tmpdir"));
        return new MultiAgentOrchestrator(scratch, "deepseek", null, false, 3);
    }

    @Test
    void testWorkPlanParsing_allRoles() throws Exception {
        String json = """
                {
                  "coder":    "Implement null-check in FileTools.readFile",
                  "reviewer": "Audit FileTools.java for null-safety issues",
                  "tester":   "Run all tests and report failures"
                }
                """;
        List<WorkItem> items = parseWorkPlan(buildOrchestrator(), json);
        assertEquals(3, items.size());
        assertEquals(AgentRole.CODER, items.get(0).role());
        assertEquals(AgentRole.REVIEWER, items.get(1).role());
        assertEquals(AgentRole.TESTER, items.get(2).role());
        assertTrue(items.get(0).instruction().contains("null-check"));
    }

    @Test
    void testWorkPlanParsing_coderOnly() throws Exception {
        String json = """
                {
                  "coder": "Add a new method getBaseDir() to FileTools.java"
                }
                """;
        List<WorkItem> items = parseWorkPlan(buildOrchestrator(), json);
        assertEquals(1, items.size());
        assertEquals(AgentRole.CODER, items.get(0).role());
    }

    @Test
    void testWorkPlanParsing_reviewerOnly() throws Exception {
        String json = """
                { "reviewer": "Check all public methods for Javadoc coverage" }
                """;
        List<WorkItem> items = parseWorkPlan(buildOrchestrator(), json);
        assertEquals(1, items.size());
        assertEquals(AgentRole.REVIEWER, items.get(0).role());
    }

    @Test
    void testWorkPlanParsing_withMarkdownFences() throws Exception {
        // LLM sometimes wraps JSON in code fences
        String json = "```json\n{ \"tester\": \"Run Maven tests\" }\n```";
        List<WorkItem> items = parseWorkPlan(buildOrchestrator(), json);
        assertEquals(1, items.size());
        assertEquals(AgentRole.TESTER, items.get(0).role());
        assertEquals("Run Maven tests", items.get(0).instruction());
    }

    @Test
    void testWorkPlanParsing_malformedJson_fallsBackToCoder() throws Exception {
        // Non-JSON response should fall back to treating whole text as a coder task
        String raw = "Sorry, I could not decompose this task.";
        List<WorkItem> items = parseWorkPlan(buildOrchestrator(), raw);
        assertEquals(1, items.size());
        assertEquals(AgentRole.CODER, items.get(0).role());
    }

    @Test
    void testAgentRoleLabels() {
        assertEquals("⚙️  [CODER]", AgentRole.CODER.label());
        assertEquals("🔍 [REVIEWER]", AgentRole.REVIEWER.label());
        assertEquals("🧪 [TESTER]", AgentRole.TESTER.label());
    }

    @Test
    void testWorkItemRecord() {
        WorkItem item = new WorkItem(AgentRole.CODER, "Fix NullPointerException");
        assertEquals(AgentRole.CODER, item.role());
        assertEquals("Fix NullPointerException", item.instruction());
    }
}
