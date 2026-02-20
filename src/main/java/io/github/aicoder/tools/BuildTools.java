package io.github.aicoder.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Build and compilation tools exposed to the LLM agent.
 */
public class BuildTools {

    private static final Logger log = LoggerFactory.getLogger(BuildTools.class);
    private static final int BUILD_TIMEOUT_SECONDS = 120;

    private final Path projectRoot;
    private final String buildCommand;

    public BuildTools(Path projectRoot) {
        this(projectRoot, "mvn");
    }

    public BuildTools(Path projectRoot, String buildCommand) {
        this.projectRoot = projectRoot;
        this.buildCommand = buildCommand;
    }

    @Tool("Compile the project to verify changes. Returns BUILD SUCCESS or compiler errors.")
    public String compileProject() {
        log.info("Compiling project at: {}", projectRoot);
        return executeCommand(buildCommand, "clean", "compile");
    }

    @Tool("Run all project tests. Returns test results or failure details.")
    public String runTests() {
        log.info("Running tests at: {}", projectRoot);
        return executeCommand(buildCommand, "test");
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
                    ? "BUILD SUCCESS"
                    : "BUILD FAILURE:\n" + truncateOutput(output);
        } catch (IOException | InterruptedException e) {
            return "ERROR: Failed to build: " + e.getMessage();
        }
    }

    private String captureOutput(Process process) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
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
}
