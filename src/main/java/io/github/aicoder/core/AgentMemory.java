package io.github.aicoder.core;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Persistent memory for the AICoder agent.
 * Stores project context, conventions, and action history in
 * .aicoder/memory.json.
 * Allows the agent to accumulate knowledge across sessions.
 */
public class AgentMemory {

    private static final Logger log = LoggerFactory.getLogger(AgentMemory.class);
    private static final String MEMORY_DIR = ".aicoder";
    private static final String MEMORY_FILE = "memory.json";
    private static final int MAX_RECENT_ACTIONS = 20;

    private final Path projectRoot;
    private final Path memoryPath;
    private MemoryData data;

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MemoryData {
        public String projectSummary = "";
        public List<String> conventions = new ArrayList<>();
        public Map<String, String> keyFiles = new LinkedHashMap<>();
        public List<ActionEntry> recentActions = new ArrayList<>();
        public String lastAuditFindings = "";

        // Phase 8: Blueprint & pinned context (session-only, not persisted)
        @com.fasterxml.jackson.annotation.JsonIgnore
        public String blueprintContent = "";
        @com.fasterxml.jackson.annotation.JsonIgnore
        public Map<String, String> pinnedFiles = new LinkedHashMap<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ActionEntry {
        public String timestamp;
        public String action;

        public ActionEntry() {
        }

        public ActionEntry(String action) {
            this.timestamp = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            this.action = action;
        }
    }

    private AgentMemory(Path projectRoot) {
        this.projectRoot = projectRoot;
        this.memoryPath = projectRoot.resolve(MEMORY_DIR).resolve(MEMORY_FILE);
        this.data = new MemoryData();
    }

    /**
     * Load memory from .aicoder/memory.json, or create empty if not found.
     */
    public static AgentMemory load(Path projectRoot) {
        AgentMemory memory = new AgentMemory(projectRoot);
        if (Files.exists(memory.memoryPath)) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                memory.data = mapper.readValue(memory.memoryPath.toFile(), MemoryData.class);
                log.info("Loaded agent memory: {} conventions, {} actions",
                        memory.data.conventions.size(), memory.data.recentActions.size());
                System.out.println("🧠 Agent memory loaded (" + memory.data.recentActions.size() + " past actions)\n");
            } catch (IOException e) {
                log.warn("Could not load memory: {}", e.getMessage());
                memory.data = new MemoryData();
            }
        } else {
            log.info("No memory found at {} — first run", memory.memoryPath);
        }
        return memory;
    }

    /**
     * Save memory to .aicoder/memory.json.
     */
    public void save() {
        try {
            Path dir = memoryPath.getParent();
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            }
            ObjectMapper mapper = new ObjectMapper();
            mapper.enable(SerializationFeature.INDENT_OUTPUT);
            mapper.writeValue(memoryPath.toFile(), data);
            log.info("Saved agent memory to {}", memoryPath);
        } catch (IOException e) {
            log.error("Failed to save memory: {}", e.getMessage());
        }
    }

    /**
     * Format memory as context for injection into the agent prompt.
     */
    public String toPromptContext() {
        StringBuilder sb = new StringBuilder();

        // ── Blueprint (highest priority) ───────────────────────────────────
        if (data.blueprintContent != null && !data.blueprintContent.isBlank()) {
            sb.append("## ⚑ Blueprint (MUST Follow — Do Not Deviate)\n");
            sb.append("You are implementing a feature based on the following approved design document. ");
            sb.append("All architectural decisions, class names, and API contracts are fixed:\n\n");
            sb.append(data.blueprintContent).append("\n\n");
        }

        // ── Pinned Working Memory ──────────────────────────────────────────
        if (data.pinnedFiles != null && !data.pinnedFiles.isEmpty()) {
            sb.append("## 📌 Pinned Files (Guaranteed Working Memory)\n");
            sb.append("These files are explicitly scoped to this task. ");
            sb.append("Always read and modify these files as part of your response:\n\n");
            data.pinnedFiles.forEach((path, content) -> {
                sb.append("### ").append(path).append("\n");
                sb.append("```\n").append(content).append("\n```\n\n");
            });
        }

        // ── Persistent Memory (from past sessions) ─────────────────────────
        if (!data.projectSummary.isBlank() || !data.conventions.isEmpty()
                || !data.recentActions.isEmpty() || !data.lastAuditFindings.isBlank()) {
            sb.append("## 🧠 Agent Memory (from previous sessions)\n");

            if (!data.projectSummary.isBlank()) {
                sb.append("**Project**: ").append(data.projectSummary).append("\n");
            }
            if (!data.conventions.isEmpty()) {
                sb.append("**Conventions**:\n");
                data.conventions.forEach(c -> sb.append("- ").append(c).append("\n"));
            }
            if (!data.keyFiles.isEmpty()) {
                sb.append("**Key files**:\n");
                data.keyFiles
                        .forEach((path, desc) -> sb.append("- `").append(path).append("`: ").append(desc).append("\n"));
            }
            if (!data.recentActions.isEmpty()) {
                sb.append("**Recent actions**:\n");
                int start = Math.max(0, data.recentActions.size() - 5);
                data.recentActions.subList(start, data.recentActions.size())
                        .forEach(a -> sb.append("- [").append(a.timestamp).append("] ").append(a.action).append("\n"));
            }
            if (!data.lastAuditFindings.isBlank()) {
                sb.append("**Last audit findings**: ").append(data.lastAuditFindings).append("\n");
            }
        }

        return sb.toString();
    }

    // ── Blueprint & Pinned file setters (Phase 8) ─────────────────────────

    /**
     * Set the blueprint spec content (injected as immutable architectural rules).
     */
    public void setBlueprint(String blueprintContent) {
        this.data.blueprintContent = blueprintContent;
        log.info("Blueprint loaded: {} chars", blueprintContent.length());
    }

    /** Pin a file and its content to the working memory for this session. */
    public void pinFile(String relativePath, String content) {
        this.data.pinnedFiles.put(relativePath, content);
        log.info("Pinned file: {}", relativePath);
    }

    /** Clear all pinned files. */
    public void clearPinnedFiles() {
        this.data.pinnedFiles.clear();
    }

    /** Warn if pinned content would overflow the LLM context window. */
    public void warnIfContextOverflow(int approxContextLimit) {
        int totalChars = data.blueprintContent.length()
                + data.pinnedFiles.values().stream().mapToInt(String::length).sum();
        int approxTokens = totalChars / 4; // ~4 chars/token
        if (approxTokens > approxContextLimit) {
            System.out.printf("⚠️  Pinned context is ~%,d tokens (limit ~%,d). "
                    + "Consider narrowing --files scope.%n", approxTokens, approxContextLimit);
        } else {
            System.out.printf("📐 Pinned context: ~%,d tokens.%n", approxTokens);
        }
    }

    /**
     * Record an action in memory.
     */
    public void addAction(String description) {
        data.recentActions.add(new ActionEntry(description));
        // Keep only last N actions
        while (data.recentActions.size() > MAX_RECENT_ACTIONS) {
            data.recentActions.remove(0);
        }
    }

    // ==== Tool methods (callable by the agent) ====

    @Tool("Recall project memory: conventions, key files, recent actions, and past findings.")
    public String recallMemory() {
        String context = toPromptContext();
        return context.isEmpty() ? "No memory stored yet. This appears to be the first run on this project." : context;
    }

    @Tool("Save a learning to memory for future sessions.")
    public String saveMemoryEntry(
            @P("Category: 'convention', 'keyFile', 'projectSummary', or 'auditFinding'") String category,
            @P("The value to store (for keyFile, use format 'path::description')") String value) {
        switch (category.toLowerCase()) {
            case "convention" -> {
                if (!data.conventions.contains(value)) {
                    data.conventions.add(value);
                }
                return "Saved convention: " + value;
            }
            case "keyfile" -> {
                String[] parts = value.split("::", 2);
                if (parts.length == 2) {
                    data.keyFiles.put(parts[0].trim(), parts[1].trim());
                    return "Saved key file: " + parts[0].trim();
                }
                return "ERROR: keyFile format should be 'path::description'";
            }
            case "projectsummary" -> {
                data.projectSummary = value;
                return "Saved project summary.";
            }
            case "auditfinding" -> {
                data.lastAuditFindings = value;
                return "Saved audit findings.";
            }
            default -> {
                return "ERROR: Unknown category '" + category
                        + "'. Use: convention, keyFile, projectSummary, or auditFinding";
            }
        }
    }

    public MemoryData getData() {
        return data;
    }
}
