package io.github.aicoder;

import io.github.aicoder.agent.AgentOrchestrator;
import io.github.aicoder.agent.MultiAgentOrchestrator;
import io.github.aicoder.agent.TestGeneratorAgent;
import io.github.aicoder.config.AiCoderConfig;
import io.github.aicoder.config.LlmProviderFactory;
import io.github.aicoder.core.AgentMemory;
import io.github.aicoder.core.CodebaseIngestor;
import io.github.aicoder.tui.InteractiveShell;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.service.AiServices;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

@Command(name = "ai-code", mixinStandardHelpOptions = true, version = "ai-code 1.0", description = "AI-Code: Autonomous Headless Coding Agent", header = {
        "",
        "     █████╗ ██╗     ██████╗ ██████╗ ██████╗ ███████╗",
        "    ██╔══██╗██║    ██╔════╝██╔═══██╗██╔══██╗██╔════╝",
        "    ███████║██║    ██║     ██║   ██║██║  ██║█████╗  ",
        "    ██╔══██║██║    ██║     ██║   ██║██║  ██║██╔══╝  ",
        "    ██║  ██║██║    ╚██████╗╚██████╔╝██████╔╝███████╗",
        "    ╚═╝  ╚═╝╚═╝     ╚═════╝ ╚═════╝ ╚═════╝ ╚══════╝",
        "",
        "    Autonomous Headless Coding Agent v1.0",
        ""
})
public class AiCoderCLI implements Callable<Integer> {

    @Parameters(index = "0", description = "The command mode: fix, refactor, audit, or test", arity = "0..1")
    private String mode;

    @Parameters(index = "1", description = "The instruction for the agent", arity = "0..1")
    private String instruction;

    @Option(names = { "-d",
            "--dir" }, description = "Target project directory (default: current directory)", defaultValue = ".")
    private Path targetDir;

    @Option(names = { "-m",
            "--model" }, description = "LLM provider: openai, anthropic, deepseek, ollama, or enterprise (default: openai)", defaultValue = "openai")
    private String model;

    @Option(names = { "--config" }, description = "Path to .ai-code.yml config file")
    private Path configPath;

    @Option(names = { "--max-retries" }, description = "Max build retry attempts (default: 3)", defaultValue = "3")
    private int maxRetries;

    @Option(names = { "--dry-run" }, description = "Preview changes without writing to disk", defaultValue = "false")
    private boolean dryRun;

    @Option(names = { "--since" }, description = "Diff-based audit: compare against branch/commit (e.g. main, HEAD~3)")
    private String sinceRef;

    @Option(names = { "-s",
            "--spec" }, description = "Path to a design/spec document (.md, .txt, .pdf) to guide the agent")
    private Path specFile;

    @Option(names = { "-f",
            "--files" }, description = "Comma-separated files to pin to context (bypasses RAG)", split = ",")
    private List<Path> pinnedFiles;

    @Option(names = { "--mcp" }, description = "Path to mcp.json config (default: auto-discover .aicoder/mcp.json)")
    private Path mcpConfig;

    @Option(names = {
            "--agents" }, description = "Enable multi-agent mode (Planner + Coder + Reviewer + Tester)", defaultValue = "false")
    private boolean multiAgentMode;

    @Option(names = {
            "--parallel" }, description = "Max parallel sub-agents in multi-agent mode (default: 3)", defaultValue = "3")
    private int parallelAgents;

    @Option(names = { "--generate-tests",
            "--gt" }, description = "Generate a full test suite for a class/file (e.g. FileTools.java)", defaultValue = "false")
    private boolean generateTests;

    @Override
    public Integer call() throws Exception {
        Path resolvedDir = targetDir.toAbsolutePath().normalize();
        if (!resolvedDir.toFile().isDirectory()) {
            System.err.println("❌ Target directory does not exist: " + resolvedDir);
            return 1;
        }

        // Load config if provided
        AiCoderConfig config = null;
        if (configPath != null) {
            config = AiCoderConfig.load(configPath);
        }

        // No mode + no --agents + no --generate-tests = interactive mode
        if (mode == null && !multiAgentMode && !generateTests) {
            InteractiveShell shell = new InteractiveShell(resolvedDir, model, config);
            shell.run();
            return 0;
        }

        // --generate-tests: spin up a TestGeneratorAgent
        if (generateTests) {
            String target = instruction != null ? instruction : mode;
            if (target == null || target.isBlank()) {
                System.err.println("❌ Specify the target class: --generate-tests \"FileTools.java\"");
                return 1;
            }
            System.out.println("╔══════════════════════════════════════════╗");
            System.out.println("║    Test Generation Agent  🧪              ║");
            System.out.println("╠══════════════════════════════════════════╣");
            System.out.printf("║  Target:    %-28s║%n", truncate(target, 28));
            System.out.printf("║  Model:     %-28s║%n", model);
            System.out.printf("║  Dir:       %-28s║%n", truncate(resolvedDir.toString(), 28));
            System.out.println("╚══════════════════════════════════════════╝");
            System.out.println();

            AgentMemory memory = AgentMemory.load(resolvedDir);
            dev.langchain4j.model.embedding.EmbeddingModel embModel = new dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel();
            CodebaseIngestor ingestor = new CodebaseIngestor(resolvedDir, embModel);

            io.github.aicoder.tools.FileTools ft = new io.github.aicoder.tools.FileTools(resolvedDir, dryRun);
            io.github.aicoder.tools.BuildTools bt = new io.github.aicoder.tools.BuildTools(resolvedDir);
            io.github.aicoder.tools.GitTools gt = new io.github.aicoder.tools.GitTools(resolvedDir);
            io.github.aicoder.tools.SearchTools st = new io.github.aicoder.tools.SearchTools(ingestor);

            TestGeneratorAgent testAgent = AiServices.builder(TestGeneratorAgent.class)
                    .chatLanguageModel(LlmProviderFactory.create(model, config))
                    .chatMemory(MessageWindowChatMemory.withMaxMessages(15))
                    .tools(ft, bt, gt, st, memory)
                    .build();

            String prompt = "Generate a comprehensive test suite for: " + target
                    + "\nProject root: " + resolvedDir
                    + "\nDiscover the test framework from existing test files first, then write the tests.";

            System.out.println("🧪 Test Generator is working...");
            System.out.println();
            String result = testAgent.generate(prompt);
            System.out.println();
            System.out.println("═".repeat(60));
            System.out.println("✅ Test Generation Complete:");
            System.out.println("═".repeat(60));
            System.out.println(result);
            memory.addAction("GENERATE-TESTS: " + target);
            memory.save();
            return 0;
        }

        // --agents mode: accepts free-form instruction without a mode keyword
        if (multiAgentMode) {
            String agentInstruction = instruction != null ? instruction : mode;
            if (agentInstruction == null || agentInstruction.isBlank()) {
                System.err.println("❌ Instruction is required in --agents mode.");
                System.err.println("   Usage: aicoder --agents \"<task description>\"");
                return 1;
            }
            System.out.println("╔══════════════════════════════════════════╗");
            System.out.println("║   AI-Code  Multi-Agent Mode  Booting...  ║");
            System.out.println("╠══════════════════════════════════════════╣");
            System.out.printf("║  Agents:    %-28s║%n", "Planner+Coder+Reviewer+Tester");
            System.out.printf("║  Parallel:  %-28s║%n", parallelAgents + " max concurrent");
            System.out.printf("║  Model:     %-28s║%n", model);
            System.out.printf("║  Target:    %-28s║%n", truncate(resolvedDir.toString(), 28));
            System.out.println("╚══════════════════════════════════════════╝");
            System.out.println();
            new MultiAgentOrchestrator(resolvedDir, model, config, dryRun, parallelAgents)
                    .execute(agentInstruction);
            return 0;
        }

        // Batch mode — validate mode
        if (!mode.matches("fix|refactor|audit|test")) {
            System.err.println("❌ Invalid mode: " + mode + ". Use: fix, refactor, audit, or test.");
            return 1;
        }

        if (instruction == null || instruction.isBlank()) {
            System.err.println("❌ Instruction is required in batch mode.");
            System.err.println("   Usage: aicoder <mode> \"<instruction>\"");
            System.err.println("   Or run with no args for interactive mode: aicoder");
            return 1;
        }

        // Print batch mode banner
        System.out.println("╔══════════════════════════════════════════╗");
        System.out.println("║       AI-Code Agent Initializing...      ║");
        System.out.println("╠══════════════════════════════════════════╣");
        System.out.println("║  Mode:      " + padRight(mode.toUpperCase(), 28) + "║");
        System.out.println("║  Target:    " + padRight(truncate(resolvedDir.toString(), 28), 28) + "║");
        System.out.println("║  Model:     " + padRight(model, 28) + "║");
        System.out.println("║  Retries:   " + padRight(String.valueOf(maxRetries), 28) + "║");
        System.out.println("║  Dry-Run:   " + padRight(String.valueOf(dryRun), 28) + "║");
        System.out.println("║  Since:     " + padRight(sinceRef != null ? sinceRef : "(auto)", 28) + "║");
        System.out.println(
                "║  Spec:      " + padRight(specFile != null ? specFile.getFileName().toString() : "(none)", 28) + "║");
        System.out.println("║  Pinned:    "
                + padRight(pinnedFiles != null ? pinnedFiles.size() + " file(s)" : "(auto-RAG)", 28) + "║");
        System.out.println("║  MCP:       "
                + padRight(mcpConfig != null ? mcpConfig.getFileName().toString() : "(auto-discover)", 28) + "║");
        System.out.println("╚══════════════════════════════════════════╝");
        System.out.println();

        // Resolve pinned file paths to strings for orchestrator
        String[] pinnedFileStrings = null;
        if (pinnedFiles != null && !pinnedFiles.isEmpty()) {
            pinnedFileStrings = pinnedFiles.stream()
                    .map(p -> p.toAbsolutePath().normalize().toString())
                    .toArray(String[]::new);
        }

        // Create and run the orchestrator (pass mcpConfig path — null = auto-discover)
        Path resolvedMcpConfig = mcpConfig != null ? mcpConfig.toAbsolutePath().normalize() : null;
        AgentOrchestrator orchestrator = new AgentOrchestrator(
                resolvedDir, model, config, maxRetries, dryRun, resolvedMcpConfig);
        orchestrator.execute(mode, instruction, sinceRef, pinnedFileStrings, specFile);

        return 0;
    }

    private static String padRight(String s, int width) {
        return String.format("%-" + width + "s", s);
    }

    private static String truncate(String s, int maxLen) {
        if (s.length() <= maxLen)
            return s;
        return "..." + s.substring(s.length() - maxLen + 3);
    }

    public static void main(String[] args) {
        // Redirect all internal SLF4J logs to file for clean terminal output
        String logDir = System.getProperty("user.dir") + "/.aicoder";
        new java.io.File(logDir).mkdirs();
        System.setProperty("org.slf4j.simpleLogger.logFile", logDir + "/session.log");
        System.setProperty("org.slf4j.simpleLogger.showDateTime", "true");
        System.setProperty("org.slf4j.simpleLogger.dateTimeFormat", "HH:mm:ss");

        int exitCode = new CommandLine(new AiCoderCLI()).execute(args);
        System.exit(exitCode);
    }
}
