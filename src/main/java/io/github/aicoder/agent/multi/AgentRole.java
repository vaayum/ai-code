package io.github.aicoder.agent.multi;

/**
 * Identifies the specialization of a sub-agent in the multi-agent system.
 * <p>
 * Each role has a dedicated system prompt and a restricted tool set:
 * <ul>
 * <li>{@link #CODER} – reads and writes code (FileTools, AstTools,
 * GitTools)</li>
 * <li>{@link #REVIEWER} – read-only analysis (readFile, searchCodebase,
 * diff)</li>
 * <li>{@link #TESTER} – compile, run tests, diagnose failures (BuildTools)</li>
 * </ul>
 */
public enum AgentRole {

    CODER("⚙️  [CODER]"),
    REVIEWER("🔍 [REVIEWER]"),
    TESTER("🧪 [TESTER]");

    private final String label;

    AgentRole(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
