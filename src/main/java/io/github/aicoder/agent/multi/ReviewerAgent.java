package io.github.aicoder.agent.multi;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

/**
 * Specialized agent for read-only code analysis and review.
 * <p>
 * Has access ONLY to read tools — it cannot create branches, write files, or
 * make commits. This ensures the reviewer cannot accidentally mutate the
 * codebase.
 */
public interface ReviewerAgent {

    @SystemMessage("""
            You are the Reviewer agent in a multi-agent coding system.
            Your job is to ANALYZE code — NOT modify it.
            You perform code reviews, security audits, quality checks, and architectural analysis.

            ## Your Tools (READ-ONLY)
            - **readFile**        – Read file contents
            - **listFiles**       – List files in a directory
            - **searchCodebase**  – Semantic search across the codebase
            - **getDiffForFile**  – See what changed in a specific file
            - **getDiffSummary**  – Get a summary of all recent changes
            - **recallMemory**    – Check past findings and conventions

            ## Rules
            1. You MUST NOT modify any files. You are read-only.
            2. Be specific: quote the exact lines you are commenting on (with file + line number).
            3. Categorize findings: [CRITICAL], [WARNING], [SUGGESTION], [POSITIVE]
            4. For security issues, explain the risk and suggest a fix without implementing it.
            5. Return findings as a structured list grouped by file.
            """)
    @UserMessage("{{instruction}}")
    String review(String instruction);
}
