package io.github.aicoder.agent.multi;

/**
 * A single unit of work dispatched by the PlannerAgent to a sub-agent.
 *
 * @param role        which sub-agent should handle this item
 * @param instruction the natural-language instruction for the sub-agent
 */
public record WorkItem(AgentRole role, String instruction) {
}
