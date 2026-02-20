package io.github.aicoder;

import io.github.aicoder.agent.AgentOrchestrator;
import io.github.aicoder.config.AiCoderConfig;
import io.github.aicoder.tui.InteractiveShell;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.nio.file.Path;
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

    @Option(names = { "--files" }, description = "Comma-separated list of files to audit", split = ",")
    private String[] files;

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

        // No mode = interactive mode
        if (mode == null) {
            InteractiveShell shell = new InteractiveShell(resolvedDir, model, config);
            shell.run();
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
        System.out.println("║  Files:     " + padRight(files != null ? files.length + " file(s)" : "(auto)", 28) + "║");
        System.out.println("╚══════════════════════════════════════════╝");
        System.out.println();

        // Create and run the orchestrator
        AgentOrchestrator orchestrator = new AgentOrchestrator(resolvedDir, model, config, maxRetries, dryRun);
        orchestrator.execute(mode, instruction, sinceRef, files);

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
