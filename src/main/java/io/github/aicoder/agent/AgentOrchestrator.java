package io.github.aicoder.agent;

import dev.langchain4j.mcp.McpToolProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.service.AiServices;
import io.github.aicoder.config.AiCoderConfig;
import io.github.aicoder.config.LlmProviderFactory;
import io.github.aicoder.config.McpServerLoader;
import io.github.aicoder.core.AgentMemory;
import io.github.aicoder.core.CodebaseIngestor;
import io.github.aicoder.tools.BuildTools;
import io.github.aicoder.tools.FileTools;
import io.github.aicoder.tools.GitTools;
import io.github.aicoder.tools.SearchTools;
import io.github.aicoder.tools.AstTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;

/**
 * The central orchestrator for the AICoder agent.
 * Configures the LLM, binds tools, and manages the conversation loop
 * with build-retry logic.
 */
public class AgentOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(AgentOrchestrator.class);

    private final Path projectRoot;
    private final String modelProvider;
    private final AiCoderConfig config;
    private final int maxRetries;
    private final boolean dryRun;
    private final Path mcpConfigPath; // null = auto-discover .aicoder/mcp.json

    private final FileTools fileTools;
    private final BuildTools buildTools;
    private final GitTools gitTools;
    private final SearchTools searchTools;
    private final AstTools astTools;

    public AgentOrchestrator(Path projectRoot, String modelProvider,
            AiCoderConfig config, int maxRetries, boolean dryRun) {
        this(projectRoot, modelProvider, config, maxRetries, dryRun, null);
    }

    public AgentOrchestrator(Path projectRoot, String modelProvider,
            AiCoderConfig config, int maxRetries, boolean dryRun, Path mcpConfigPath) {
        this.projectRoot = projectRoot;
        this.modelProvider = config != null ? config.getProvider() : modelProvider;
        this.config = config;
        this.maxRetries = config != null ? config.getMaxRetries() : maxRetries;
        this.dryRun = dryRun;
        this.mcpConfigPath = mcpConfigPath;

        this.fileTools = new FileTools(projectRoot, dryRun);
        this.buildTools = new BuildTools(projectRoot);
        this.gitTools = new GitTools(projectRoot);

        // Initialize RAG engine
        dev.langchain4j.model.embedding.EmbeddingModel embeddingModel = new dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel();
        CodebaseIngestor ingestor = new CodebaseIngestor(projectRoot, embeddingModel);
        this.searchTools = new SearchTools(ingestor);
        this.astTools = new AstTools(projectRoot);
    }

    /**
     * Execute a task with build-retry loop.
     *
     * @param sinceRef optional git reference for diff-based audit
     * @param files    optional explicit file list to pin (highest priority)
     * @param specFile optional path to a design document (MD/PDF Blueprint)
     */
    public void execute(String mode, String instruction, String sinceRef, String[] files, Path specFile) {
        log.info("=== AI-Code Agent ===");
        log.info("Mode: {}", mode);
        log.info("Target: {}", projectRoot);
        log.info("Model: {}", modelProvider);

        // Step 0: Load agent memory
        AgentMemory memory = AgentMemory.load(projectRoot);

        // Step 0a: Load spec/blueprint if provided
        if (specFile != null) {
            try {
                String blueprint = searchTools.getIngestor().loadSpecDocument(specFile.toAbsolutePath().normalize());
                memory.setBlueprint(blueprint);
                System.out.printf("📋 Blueprint loaded: %s (%,d chars)%n%n",
                        specFile.getFileName(), blueprint.length());
            } catch (IOException e) {
                System.err.println("⚠️  Could not load spec file: " + e.getMessage());
            }
        }

        // Step 0b: Pin explicit files into working memory
        if (files != null && files.length > 0) {
            System.out.println("📌 Pinning " + files.length + " file(s) to working memory:");
            for (String filePath : files) {
                Path resolved = toAbsolute(filePath);
                if (java.nio.file.Files.exists(resolved)) {
                    try {
                        String content = java.nio.file.Files.readString(resolved);
                        String relPath = projectRoot.relativize(resolved).toString();
                        memory.pinFile(relPath, content);
                        System.out.printf("   ✓ %s (%,d chars)%n", relPath, content.length());
                    } catch (IOException e) {
                        System.err.println("   ✗ Could not read: " + filePath);
                    }
                } else {
                    System.err.println("   ✗ Not found: " + filePath);
                }
            }
            // ~128k token context limit for DeepSeek
            memory.warnIfContextOverflow(100_000);
            System.out.println();
        }

        String memoryContext = memory.toPromptContext();

        // Step 1: Resolve context (priority: --files > --since > auto-detect > full)
        String contextSummary;
        String effectiveRef = null;

        if (files != null && files.length > 0) {
            // Explicit file list — highest priority
            contextSummary = buildManualFileContext(files);
        } else {
            effectiveRef = resolveDiffBaseline(sinceRef);
            if (effectiveRef != null) {
                contextSummary = buildDiffContext(effectiveRef);
                if (contextSummary == null) {
                    System.out.println("✅ No changes detected since " + effectiveRef + ". Nothing to audit.\n");
                    return;
                }
            } else {
                contextSummary = buildFullContext();
            }
        }

        if (dryRun) {
            System.out.println("🔒 DRY-RUN MODE: No files will be modified.\n");
        }

        // Step 3: Create the LLM client
        ChatLanguageModel chatModel = LlmProviderFactory.create(modelProvider, config);

        // Step 3b: Load MCP tool provider (if any servers configured)
        McpServerLoader mcpLoader = new McpServerLoader(projectRoot);
        McpToolProvider mcpToolProvider = (mcpConfigPath != null)
                ? mcpLoader.loadFrom(mcpConfigPath)
                : mcpLoader.loadDefault();

        // Step 4: Create AI Service — wire built-in tools + dynamic MCP tools
        var builder = AiServices.builder(AiCoderAgent.class)
                .chatLanguageModel(chatModel)
                .chatMemory(MessageWindowChatMemory.withMaxMessages(15))
                .tools(fileTools, buildTools, gitTools, searchTools, astTools, memory);

        if (mcpToolProvider != null) {
            builder.toolProvider(mcpToolProvider);
        }

        AiCoderAgent agent = builder.build();

        // Step 5: Execute with retry loop
        System.out.println("🤖 Agent is working on your task...\n");
        String prompt = buildPrompt(mode, instruction, contextSummary, effectiveRef, memoryContext);
        String lastResponse = null;

        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                lastResponse = agent.chat(prompt);

                if (lastResponse.contains("BUILD SUCCESS") || mode.equals("audit")) {
                    break;
                }

                if (attempt < maxRetries && lastResponse.contains("BUILD FAILURE")) {
                    System.out.println("\n🔄 Build failed. Retry " + attempt + "/" + maxRetries + "...\n");
                    prompt = "Build failed. Fix the errors and compile again.";
                }
            } catch (Exception e) {
                log.error("Agent error on attempt {}", attempt, e);
                if (attempt == maxRetries) {
                    System.err.println("\n❌ Agent failed after " + maxRetries + " attempts: " + e.getMessage());
                    return;
                }
                prompt = "An error occurred: " + e.getMessage() + ". Please try a different approach.";
            }
        }

        System.out.println("\n" + "═".repeat(60));
        System.out.println("✅ AI-Code completed. Summary:");
        System.out.println("═".repeat(60));
        System.out.println(lastResponse);

        // Save memory with action log
        memory.addAction(mode.toUpperCase() + ": " + instruction);
        if (lastResponse != null && mode.equals("audit")) {
            String findings = lastResponse.length() > 500 ? lastResponse.substring(0, 500) + "..." : lastResponse;
            memory.getData().lastAuditFindings = findings;
        }
        memory.save();
    }

    /**
     * Resolve the diff baseline:
     * - If --since was explicitly set, use it
     * - If on a feature branch, auto-detect merge-base with main
     * - If on main, return null (full audit)
     */
    private String resolveDiffBaseline(String sinceRef) {
        if (sinceRef != null && !sinceRef.isBlank()) {
            System.out.println("📊 Diff mode: comparing against '" + sinceRef + "'\n");
            return sinceRef;
        }

        // Auto-detect: are we on a feature branch?
        String autoRef = gitTools.detectBaseBranch();
        if (autoRef != null) {
            String branch = gitTools.getCurrentBranch();
            System.out.println("🔀 Feature branch '" + branch + "' detected.");
            System.out.println("📊 Auto-diff against merge-base: " + autoRef.substring(0, Math.min(8, autoRef.length()))
                    + "...\n");
            return autoRef;
        }

        return null; // Full audit
    }

    /**
     * Build context from git diff — only changed files.
     * Returns null if no changes detected.
     */
    private String buildDiffContext(String sinceRef) {
        String changedFiles = gitTools.getChangedFilesList(sinceRef);
        if (changedFiles.isBlank() || changedFiles.startsWith("ERROR")) {
            return null;
        }

        String[] files = changedFiles.trim().split("\n");
        System.out.println("📝 " + files.length + " file(s) changed:\n");

        StringBuilder context = new StringBuilder();
        context.append("Changed files (").append(files.length).append("):\n");
        for (String file : files) {
            String trimmed = file.trim();
            if (!trimmed.isEmpty()) {
                context.append("- ").append(trimmed).append("\n");
                System.out.println("   • " + trimmed);
            }
        }

        // Add compact diff stats
        String diffStats = gitTools.getDiffSummary(sinceRef);
        if (!diffStats.startsWith("ERROR")) {
            context.append("\nDiff stats:\n").append(diffStats);
        }

        System.out.println();
        return context.toString();
    }

    /**
     * Build context from manually specified files.
     */
    private String buildManualFileContext(String[] files) {
        System.out.println("📌 Manual file selection: " + files.length + " file(s)\n");

        StringBuilder context = new StringBuilder();
        context.append("Specified files (").append(files.length).append("):\n");

        for (String file : files) {
            String trimmed = file.trim();
            Path filePath = projectRoot.resolve(trimmed);
            if (java.nio.file.Files.exists(filePath)) {
                try {
                    long lines = java.nio.file.Files.lines(filePath).count();
                    context.append("- ").append(trimmed).append(" (").append(lines).append(" lines)\n");
                    System.out.println("   ✓ " + trimmed + " (" + lines + " lines)");
                } catch (IOException e) {
                    context.append("- ").append(trimmed).append(" (binary/unreadable)\n");
                    System.out.println("   ✓ " + trimmed + " (binary)");
                }
            } else {
                context.append("- ").append(trimmed).append(" [NOT FOUND]\n");
                System.out.println("   ✗ " + trimmed + " [NOT FOUND]");
            }
        }

        System.out.println();
        return context.toString();
    }

    /**
     * Build full context — ingest codebase and list files.
     */
    private String buildFullContext() {
        System.out.println("📁 Full audit mode — scanning entire codebase.\n");
        try {
            System.out.println("🔍 Indexing codebase...");
            CodebaseIngestor ingestor = searchTools.getIngestor();
            ingestor.ingest();
            System.out.println("✅ Indexed " + ingestor.getTotalChunks() + " code chunks.\n");
        } catch (IOException e) {
            System.err.println("⚠️  Codebase indexing failed: " + e.getMessage());
        }
        return buildFilesSummary();
    }

    private String buildPrompt(String mode, String instruction, String context, String sinceRef, String memoryContext) {
        String modeContext = switch (mode.toLowerCase()) {
            case "fix" -> "FIX mode: Identify and fix bugs, errors, or issues.";
            case "refactor" -> "REFACTOR mode: Improve code structure, readability, and design.";
            case "audit" -> "AUDIT mode: Analyze quality and report findings. Do NOT modify files.";
            case "test" -> "TEST mode: Run tests and fix any failures. Focus on test execution and fixing test issues.";
            default -> "Execute the following task.";
        };

        StringBuilder sb = new StringBuilder();
        sb.append("## Mode\n").append(modeContext);
        sb.append("\n\n## Task\n").append(instruction);

        // Inject memory context if available
        if (memoryContext != null && !memoryContext.isEmpty()) {
            sb.append("\n\n").append(memoryContext);
        }

        if (sinceRef != null) {
            sb.append("\n\n## Diff-Based Analysis\n");
            sb.append("Only review the CHANGED files listed below. Use getDiffForFile to see actual diffs.\n");
            sb.append("Use readFile to see full file context when needed.\n\n");
            sb.append(context);
        } else if (context != null && !context.isEmpty()) {
            sb.append("\n\n## Project Files (use readFile/searchCodebase to explore)\n");
            sb.append(context);
        }

        // Remind agent about memory tools
        sb.append("\n\n## Memory\n");
        sb.append("Use saveMemoryEntry() to store conventions, key files, or findings for future sessions.\n");
        sb.append("Use recallMemory() to check what you've learned in past sessions.\n");

        return sb.toString();
    }

    private String buildFilesSummary() {
        StringBuilder sb = new StringBuilder();
        try {
            java.nio.file.Files.walk(projectRoot)
                    .filter(java.nio.file.Files::isRegularFile)
                    .filter(p -> !p.toString().contains(".git"))
                    .filter(p -> !p.toString().contains("/target/"))
                    .filter(p -> !p.toString().contains("/node_modules/"))
                    .filter(p -> !p.toString().contains("/__pycache__/"))
                    .filter(p -> !p.toString().contains("/.venv/"))
                    .sorted()
                    .limit(50)
                    .forEach(p -> sb.append("- ").append(projectRoot.relativize(p)).append("\n"));
        } catch (IOException e) {
            log.warn("Could not build file summary: {}", e.getMessage());
        }
        return sb.toString();
    }

    /**
     * Resolve a file path as absolute, or relative to projectRoot if not absolute.
     */
    private Path toAbsolute(String filePath) {
        Path p = Path.of(filePath);
        return p.isAbsolute() ? p.normalize() : projectRoot.resolve(filePath).normalize();
    }
}
