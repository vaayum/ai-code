package io.github.aicoder.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import io.github.aicoder.tui.PermissionGate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * File system tools exposed to the LLM agent.
 * Supports dry-run mode for safe previewing.
 */
public class FileTools {

    private static final Logger log = LoggerFactory.getLogger(FileTools.class);
    private final Path projectRoot;
    private final boolean dryRun;
    private PermissionGate permissionGate;

    public FileTools(Path projectRoot) {
        this(projectRoot, false);
    }

    public FileTools(Path projectRoot, boolean dryRun) {
        this.projectRoot = projectRoot;
        this.dryRun = dryRun;
    }

    /** Set the permission gate for interactive diff approval. */
    public void setPermissionGate(PermissionGate gate) {
        this.permissionGate = gate;
    }

    @Tool("Read the complete contents of a file. Returns the file content with line numbers.")
    public String readFile(
            @P("Relative path from project root, e.g. src/main/java/com/app/MyClass.java") String filePath) {
        Path resolved = projectRoot.resolve(filePath).normalize();

        if (!resolved.startsWith(projectRoot)) {
            return "ERROR: Path traversal detected. File path must be within the project root.";
        }
        if (!Files.exists(resolved)) {
            return "ERROR: File not found: " + filePath;
        }

        try {
            String content = Files.readString(resolved);
            StringBuilder numbered = new StringBuilder();
            String[] lines = content.split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                numbered.append(String.format("%4d | %s%n", i + 1, lines[i]));
            }
            log.info("Read file: {} ({} lines)", filePath, lines.length);
            return numbered.toString();
        } catch (IOException e) {
            log.error("Failed to read file: {}", filePath, e);
            return "ERROR: Failed to read file: " + e.getMessage();
        }
    }

    @Tool("Create a new file with the given content. Fails if the file already exists.")
    public String createFile(
            @P("Relative path for the new file") String filePath,
            @P("The complete content to write") String content) {
        Path resolved = projectRoot.resolve(filePath).normalize();

        if (!resolved.startsWith(projectRoot)) {
            return "ERROR: Path traversal detected.";
        }
        if (Files.exists(resolved)) {
            return "ERROR: File already exists: " + filePath + ". Use updateFile to modify it.";
        }

        if (dryRun) {
            return "DRY-RUN: Would create file " + filePath + " (" + content.length() + " chars)";
        }

        // Show diff and get approval in interactive mode
        if (permissionGate != null && permissionGate.isInteractive()) {
            boolean approved = permissionGate.requestPermissionWithDiff(
                    "Create new file: " + filePath, filePath, "", content);
            if (!approved) {
                return "DENIED: User declined file creation for " + filePath;
            }
        }

        try {
            Files.createDirectories(resolved.getParent());
            Files.writeString(resolved, content);
            log.info("Created file: {}", filePath);
            return "SUCCESS: File created at " + filePath;
        } catch (IOException e) {
            log.error("Failed to create file: {}", filePath, e);
            return "ERROR: Failed to create file: " + e.getMessage();
        }
    }

    @Tool("Update an existing file by replacing a specific block of code. The searchBlock MUST be an EXACT match.")
    public String updateFile(
            @P("Relative path to the file") String filePath,
            @P("EXACT block of code to find (must match character-for-character)") String searchBlock,
            @P("New code to replace the searchBlock with") String replaceBlock) {
        Path resolved = projectRoot.resolve(filePath).normalize();

        if (!resolved.startsWith(projectRoot)) {
            return "ERROR: Path traversal detected.";
        }
        if (!Files.exists(resolved)) {
            return "ERROR: File not found: " + filePath;
        }

        try {
            String currentContent = Files.readString(resolved);

            if (!currentContent.contains(searchBlock)) {
                return "ERROR: Could not find the exact searchBlock in " + filePath + ". "
                        + "Please use readFile to get the current content and try again.";
            }

            int count = 0;
            int idx = 0;
            while ((idx = currentContent.indexOf(searchBlock, idx)) != -1) {
                count++;
                idx += searchBlock.length();
            }

            if (count > 1) {
                return "ERROR: Found " + count + " occurrences of the searchBlock. "
                        + "Provide a larger, more unique block to avoid ambiguous replacements.";
            }

            if (dryRun) {
                return "DRY-RUN: Would replace in " + filePath + ":\n"
                        + "--- REMOVE ---\n" + searchBlock + "\n"
                        + "+++ ADD +++\n" + replaceBlock;
            }

            String updatedContent = currentContent.replace(searchBlock, replaceBlock);

            // Show diff and get approval in interactive mode
            if (permissionGate != null && permissionGate.isInteractive()) {
                boolean approved = permissionGate.requestPermissionWithDiff(
                        "Update file: " + filePath, filePath, currentContent, updatedContent);
                if (!approved) {
                    return "DENIED: User declined the update to " + filePath;
                }
            }

            Files.writeString(resolved, updatedContent);
            log.info("Updated file: {} (replaced {} → {} chars)", filePath,
                    searchBlock.length(), replaceBlock.length());
            return "SUCCESS: File " + filePath + " updated successfully.";
        } catch (IOException e) {
            log.error("Failed to update file: {}", filePath, e);
            return "ERROR: Failed to update file: " + e.getMessage();
        }
    }

    @Tool("List all files in a directory recursively.")
    public String listFiles(
            @P("Relative path to directory, e.g. 'src/main/java' or '.'") String dirPath) {
        Path resolved = projectRoot.resolve(dirPath).normalize();

        if (!resolved.startsWith(projectRoot)) {
            return "ERROR: Path traversal detected.";
        }
        if (!Files.isDirectory(resolved)) {
            return "ERROR: Not a directory: " + dirPath;
        }

        try {
            StringBuilder sb = new StringBuilder();
            sb.append("Files in ").append(dirPath).append(":\n");
            Files.walk(resolved)
                    .filter(Files::isRegularFile)
                    .filter(p -> !p.toString().contains(".git"))
                    .filter(p -> !p.toString().contains("/target/"))
                    .sorted()
                    .forEach(p -> sb.append("  ").append(projectRoot.relativize(p)).append("\n"));
            return sb.toString();
        } catch (IOException e) {
            log.error("Failed to list directory: {}", dirPath, e);
            return "ERROR: Failed to list directory: " + e.getMessage();
        }
    }
}
