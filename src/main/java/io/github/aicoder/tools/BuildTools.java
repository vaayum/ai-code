package io.github.aicoder.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Build and compilation tools exposed to the LLM agent.
 * Auto-detects the build system from project files.
 */
public class BuildTools {

    private static final Logger log = LoggerFactory.getLogger(BuildTools.class);
    private static final int BUILD_TIMEOUT_SECONDS = 120;

    private final Path projectRoot;
    private final String buildSystem;
    private final String[] compileCommand;
    private final String[] testCommand;

    /** Error patterns: each captures (1) file path and (2) line number. */
    private static final List<ErrorPattern> ERROR_PATTERNS = List.of(
            // Maven/javac: [ERROR] /path/File.java:[42,5] error: msg
            new ErrorPattern("maven",
                    Pattern.compile("\\[ERROR\\]\\s+(.+\\.java):\\[(\\d+),\\d+\\]\\s+(.+)")),
            // Gradle: e: file:///path/File.kt:42:5 msg
            new ErrorPattern("gradle",
                    Pattern.compile("e:\\s+(?:file://)?(.+\\.(?:java|kt|kts)):(\\d+):\\d+\\s+(.+)")),
            // TypeScript/Node: src/file.ts(42,5): error TS1234: msg
            new ErrorPattern("typescript",
                    Pattern.compile("(.+\\.tsx?)\\((\\d+),\\d+\\):\\s+(.+)")),
            // ESLint/generic JS: /path/file.js:42:5 error msg
            new ErrorPattern("javascript",
                    Pattern.compile("(.+\\.(?:jsx?|tsx?|mjs|cjs)):(\\d+):\\d+\\s+(.+)")),
            // Rust/Cargo: --> src/file.rs:42:5
            new ErrorPattern("rust",
                    Pattern.compile("-->\\s+(.+\\.rs):(\\d+):(\\d+)")),
            // Go: ./file.go:42:5: msg
            new ErrorPattern("go",
                    Pattern.compile("(.+\\.go):(\\d+):\\d+:\\s+(.+)")),
            // Python: File "path.py", line 42
            new ErrorPattern("python",
                    Pattern.compile("File \"(.+\\.py)\",\\s+line (\\d+)")),
            // GCC/Clang: file.c:42:5: error: msg
            new ErrorPattern("gcc",
                    Pattern.compile("(.+\\.(?:c|cpp|cc|cxx|h|hpp)):(\\d+):\\d+:\\s+(?:error|warning):\\s+(.+)")));

    public BuildTools(Path projectRoot) {
        this.projectRoot = projectRoot;

        // Auto-detect build system
        if (Files.exists(projectRoot.resolve("pom.xml"))) {
            buildSystem = "Maven";
            compileCommand = new String[] { "mvn", "clean", "compile" };
            testCommand = new String[] { "mvn", "test" };
        } else if (Files.exists(projectRoot.resolve("build.gradle"))
                || Files.exists(projectRoot.resolve("build.gradle.kts"))) {
            buildSystem = "Gradle";
            compileCommand = new String[] { "gradle", "build" };
            testCommand = new String[] { "gradle", "test" };
        } else if (Files.exists(projectRoot.resolve("package.json"))) {
            buildSystem = "Node.js";
            compileCommand = new String[] { "npm", "run", "build" };
            testCommand = new String[] { "npm", "test" };
        } else if (Files.exists(projectRoot.resolve("Cargo.toml"))) {
            buildSystem = "Cargo";
            compileCommand = new String[] { "cargo", "build" };
            testCommand = new String[] { "cargo", "test" };
        } else if (Files.exists(projectRoot.resolve("go.mod"))) {
            buildSystem = "Go";
            compileCommand = new String[] { "go", "build", "./..." };
            testCommand = new String[] { "go", "test", "./..." };
        } else if (Files.exists(projectRoot.resolve("pyproject.toml"))
                || Files.exists(projectRoot.resolve("setup.py"))
                || Files.exists(projectRoot.resolve("requirements.txt"))) {
            buildSystem = "Python";
            compileCommand = new String[] { "python", "-m", "py_compile" };
            testCommand = new String[] { "python", "-m", "pytest" };
        } else if (Files.exists(projectRoot.resolve("Makefile"))) {
            buildSystem = "Make";
            compileCommand = new String[] { "make" };
            testCommand = new String[] { "make", "test" };
        } else {
            buildSystem = "Unknown";
            compileCommand = new String[] { "echo", "No build system detected" };
            testCommand = new String[] { "echo", "No test system detected" };
        }

        log.info("Detected build system: {} at {}", buildSystem, projectRoot);
    }

    /** Constructor with explicit build command (overrides auto-detection). */
    public BuildTools(Path projectRoot, String buildCommand) {
        this.projectRoot = projectRoot;
        this.buildSystem = "Custom (" + buildCommand + ")";
        this.compileCommand = new String[] { buildCommand, "clean", "compile" };
        this.testCommand = new String[] { buildCommand, "test" };
    }

    @Tool("Show the detected build system for this project.")
    public String getBuildSystem() {
        return "Detected build system: " + buildSystem + " at " + projectRoot;
    }

    @Tool("Returns a structured summary of the build configuration for this project.")
    public String getBuildInfo() {
        return String.format("Build Configuration:\n  System:   %s\n  Root:     %s\n  Timeout:  %ds", 
            buildSystem, projectRoot, BUILD_TIMEOUT_SECONDS);
    }

    @Tool("Compile the project to verify changes. Returns BUILD SUCCESS or compiler errors.")
    public String compileProject() {
        log.info("Compiling project ({}) at: {}", buildSystem, projectRoot);
        return executeCommand(compileCommand);
    }

    @Tool("Run all project tests. Returns test results or failure details.")
    public String runTests() {
        log.info("Running tests ({}) at: {}", buildSystem, projectRoot);
        return executeCommand(testCommand);
    }

    @Tool("Execute a shell command in the project directory.")
    public String executeShellCommand(
            @P("The shell command to execute") String command) {
        log.info("Executing: {}", command);
        try {
            ProcessBuilder pb = new ProcessBuilder("sh", "-c", command);
            pb.directory(projectRoot.toFile());
            pb.redirectErrorStream(true);

            Process process = pb.start();
            String output = captureOutput(process);
            boolean completed = process.waitFor(BUILD_TIMEOUT_SECONDS, TimeUnit.SECONDS);

            if (!completed) {
                process.destroyForcibly();
                return "ERROR: Command timed out after " + BUILD_TIMEOUT_SECONDS + "s.";
            }

            int exitCode = process.exitValue();
            return (exitCode == 0 ? "COMMAND SUCCESS" : "COMMAND FAILED (exit " + exitCode + ")")
                    + ":\n" + truncateOutput(output);
        } catch (IOException | InterruptedException e) {
            return "ERROR: " + e.getMessage();
        }
    }

    @Tool("Compile and return structured error diagnostics. Parses compiler errors into file, line, message with source context. Supports Java/Maven, Gradle, TypeScript, Rust, Go, Python, and C/C++.")
    public String compileAndDiagnose() {
        log.info("Compiling with diagnostics ({}) at: {}", buildSystem, projectRoot);
        try {
            ProcessBuilder pb = new ProcessBuilder(compileCommand);
            pb.directory(projectRoot.toFile());
            pb.redirectErrorStream(true);

            Process process = pb.start();
            String output = captureOutput(process);
            boolean completed = process.waitFor(BUILD_TIMEOUT_SECONDS, TimeUnit.SECONDS);

            if (!completed) {
                process.destroyForcibly();
                return "ERROR: Build timed out after " + BUILD_TIMEOUT_SECONDS + "s.";
            }

            if (process.exitValue() == 0) {
                return "BUILD SUCCESS (" + buildSystem + ") — no errors.";
            }

            // Parse errors with multi-language patterns
            return parseCompilerErrors(output);
        } catch (IOException | InterruptedException e) {
            return "ERROR: Failed to build: " + e.getMessage();
        }
    }

    /**
     * Parse compiler output using multi-language error patterns.
     * Tries all patterns and collects matches.
     */
    private String parseCompilerErrors(String rawOutput) {
        StringBuilder result = new StringBuilder();
        result.append("BUILD FAILURE (").append(buildSystem).append(") — Compiler Errors:\n\n");

        String[] lines = rawOutput.split("\n");
        int errorCount = 0;
        List<String> errors = new ArrayList<>();

        for (String line : lines) {
            for (ErrorPattern ep : ERROR_PATTERNS) {
                Matcher m = ep.pattern.matcher(line);
                if (m.find()) {
                    String filePart = m.group(1);
                    int lineNum = -1;
                    String message = m.groupCount() >= 3 ? m.group(3) : line.trim();

                    try {
                        lineNum = Integer.parseInt(m.group(2));
                    } catch (NumberFormatException ignored) {
                    }

                    // Make file path relative
                    String relativePath = makeRelative(filePart);

                    errorCount++;
                    StringBuilder entry = new StringBuilder();
                    entry.append("── Error ").append(errorCount).append(" ──\n");
                    entry.append("  File:    ").append(relativePath).append("\n");
                    if (lineNum > 0) {
                        entry.append("  Line:    ").append(lineNum).append("\n");
                    }
                    entry.append("  Message: ").append(message).append("\n");

                    // Include ±5 lines of source context
                    if (lineNum > 0) {
                        String context = getSourceContext(relativePath, lineNum, 5);
                        if (context != null) {
                            entry.append("  Context:\n").append(context);
                        }
                    }

                    errors.add(entry.toString());
                    break; // First matching pattern wins for this line
                }
            }
        }

        if (errors.isEmpty()) {
            result.append("(Could not parse specific errors. Raw output below)\n\n");
            result.append(truncateOutput(rawOutput));
        } else {
            for (String error : errors) {
                result.append(error).append("\n");
            }
            result.append("Total: ").append(errorCount)
                    .append(" error(s). Fix them and compile again.");
        }

        return result.toString();
    }

    /** Make an absolute file path relative to the project root. */
    private String makeRelative(String filePath) {
        String rootStr = projectRoot.toString();
        if (filePath.startsWith(rootStr)) {
            String relative = filePath.substring(rootStr.length());
            if (relative.startsWith("/")) {
                relative = relative.substring(1);
            }
            return relative;
        }
        return filePath;
    }

    /**
     * Read ±contextRadius lines around the given line number from a source file.
     */
    private String getSourceContext(String relativePath, int lineNum, int contextRadius) {
        try {
            Path filePath = projectRoot.resolve(relativePath);
            if (!Files.exists(filePath))
                return null;

            List<String> allLines = Files.readAllLines(filePath);
            int start = Math.max(0, lineNum - contextRadius - 1);
            int end = Math.min(allLines.size(), lineNum + contextRadius);

            StringBuilder sb = new StringBuilder();
            for (int i = start; i < end; i++) {
                String marker = (i == lineNum - 1) ? " >> " : "    ";
                sb.append(String.format("  %s%4d | %s%n", marker, i + 1, allLines.get(i)));
            }
            return sb.toString();
        } catch (IOException e) {
            return null;
        }
    }

    private String executeCommand(String... args) {
        try {
            ProcessBuilder pb = new ProcessBuilder(args);
            pb.directory(projectRoot.toFile());
            pb.redirectErrorStream(true);

            Process process = pb.start();
            String output = captureOutput(process);
            boolean completed = process.waitFor(BUILD_TIMEOUT_SECONDS, TimeUnit.SECONDS);

            if (!completed) {
                process.destroyForcibly();
                return "ERROR: Build timed out after " + BUILD_TIMEOUT_SECONDS + "s.";
            }

            return process.exitValue() == 0
                    ? "BUILD SUCCESS (" + buildSystem + ")"
                    : "BUILD FAILURE (" + buildSystem + "):\n" + truncateOutput(output);
        } catch (IOException | InterruptedException e) {
            return "ERROR: Failed to build: " + e.getMessage();
        }
    }

    private String captureOutput(Process process) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append("\n");
            }
        }
        return sb.toString();
    }

    private String truncateOutput(String output) {
        int maxChars = 4000;
        if (output.length() <= maxChars)
            return output;
        return "... (truncated, showing last " + maxChars + " chars) ...\n"
                + output.substring(output.length() - maxChars);
    }

    /** Holds a named regex pattern for parsing compiler errors. */
    private record ErrorPattern(String name, Pattern pattern) {
    }
}
