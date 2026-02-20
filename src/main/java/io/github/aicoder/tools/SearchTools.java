package io.github.aicoder.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import io.github.aicoder.core.CodebaseIngestor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Semantic search tool for finding relevant code via RAG.
 */
public class SearchTools {

    private static final Logger log = LoggerFactory.getLogger(SearchTools.class);
    private final CodebaseIngestor ingestor;

    public SearchTools(CodebaseIngestor ingestor) {
        this.ingestor = ingestor;
    }

    public CodebaseIngestor getIngestor() {
        return ingestor;
    }

    @Tool("Search the codebase for code relevant to a natural language query.")
    public String searchCodebase(
            @P("Natural language query, e.g. 'database connection handling'") String query) {
        log.info("Searching codebase: {}", query);
        return ingestor.search(query, 5);
    }

    @Tool("Search with a specific result limit.")
    public String searchCodebaseWithLimit(
            @P("Natural language query") String query,
            @P("Max results (1-10)") int maxResults) {
        int clamped = Math.max(1, Math.min(10, maxResults));
        return ingestor.search(query, clamped);
    }
}
