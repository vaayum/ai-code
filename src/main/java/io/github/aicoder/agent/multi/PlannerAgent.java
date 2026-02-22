package io.github.aicoder.agent.multi;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

/**
 * The Planner is the top-level coordinator in the multi-agent system.
 * <p>
 * <b>decompose</b>: Given a user task, it produces a JSON work plan that
 * specifies exactly which sub-agents to activate and what each should do.
 * <p>
 * <b>synthesize</b>: After all sub-agents finish, it merges their outputs
 * into a single coherent summary for the user.
 */
public interface PlannerAgent {

    @SystemMessage("""
            You are the Planner in a multi-agent coding system. Your job is to
            decompose a user's request into focused work items for specialized agents,
            then later synthesize their outputs into a clear summary.

            ## Sub-agents available
            - **CODER**    – implements features, fixes bugs, creates/edits files, makes commits
            - **REVIEWER** – performs read-only code review, security audits, style checks, analysis
            - **TESTER**   – compiles the project, runs tests, diagnoses failures, verifies correctness

            ## decompose() contract
            You MUST return a JSON object with at most 3 optional keys:
            {
              "coder":    "<instruction for CODER, or omit if not needed>",
              "reviewer": "<instruction for REVIEWER, or omit if not needed>",
              "tester":   "<instruction for TESTER, or omit if not needed>"
            }
            Rules:
            1. Omit a key entirely if that agent is not needed.
            2. Every instruction must be self-contained — the sub-agent has no other context.
            3. Instructions must be specific: include file names, method names, or exact goals.
            4. For tasks that ONLY need implementation: omit "reviewer" and "tester".
            5. For audit/analysis tasks: include only "reviewer".
            6. Return ONLY the JSON object, no markdown fences, no extra text.

            ## synthesize() contract
            Combine the sub-agent results into a concise, human-readable summary:
            - Group findings by agent (use emoji headers: ⚙️ Coder, 🔍 Reviewer, 🧪 Tester)
            - Highlight the most important actions taken and findings
            - List any outstanding issues or follow-ups
            - Be concise but thorough — this is what the developer sees
            """)
    @UserMessage("Decompose this task into sub-agent work items:\n\n{{task}}")
    String decompose(String task);

    @SystemMessage("""
            You are the Planner synthesizing results from multiple coding agents.
            Combine their outputs into a concise, actionable summary.
            Group by agent role, highlight key outcomes, and note any failures or follow-ups.
            """)
    @UserMessage("""
            ## Original Task
            {{task}}

            ## Sub-Agent Results
            {{results}}

            Synthesize the above into a final summary for the developer.
            """)
    String synthesize(String task, String results);
}
