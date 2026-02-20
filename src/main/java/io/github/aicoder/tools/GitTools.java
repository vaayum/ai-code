package io.github.aicoder.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Git tools for sandboxing agent changes and diff-based analysis.
 */
public class GitTools {

    private static final Logger log = LoggerFactory.getLogger(GitTools.class);
    private static final Set<String> MAIN_BRANCHES = Set.of("main", "master", "develop", "dev");

    private final Path projectRoot;

    public GitTools(Path projectRoot) {
        this.projectRoot = projectRoot;
    }

    @Tool("Create and switch to a new Git branch. Branch is prefixed with 'aicoder/'.")
    public String checkoutNewBranch(
            @P("Short descriptive name, e.g. 'fix-nullpointer'") String branchName) {
        String fullBranchName = "aicoder/" + sanitizeBranchName(branchName);
        log.info("Creating branch: {}", fullBranchName);

        try {
            Repository repo = new FileRepositoryBuilder()
                    .setGitDir(projectRoot.resolve(".git").toFile())
                    .build();
            Git git = new Git(repo);

            git.checkout()
                    .setCreateBranch(true)
                    .setName(fullBranchName)
                    .call();

            return "SUCCESS: Checked out branch '" + fullBranchName + "'. All changes will be on this branch.";
        } catch (IOException | GitAPIException e) {
            log.error("Failed to create branch: {}", fullBranchName, e);
            return "ERROR: Failed to create branch: " + e.getMessage();
        }
    }

    @Tool("Get current Git status showing modified, added, and untracked files.")
    public String getGitStatus() {
        try {
            Repository repo = new FileRepositoryBuilder()
                    .setGitDir(projectRoot.resolve(".git").toFile())
                    .build();
            Git git = new Git(repo);
            var status = git.status().call();

            StringBuilder sb = new StringBuilder();
            sb.append("Branch: ").append(repo.getBranch()).append("\n");

            if (!status.getModified().isEmpty()) {
                sb.append("\nModified:\n");
                status.getModified().forEach(f -> sb.append("  M ").append(f).append("\n"));
            }
            if (!status.getAdded().isEmpty()) {
                sb.append("\nAdded:\n");
                status.getAdded().forEach(f -> sb.append("  A ").append(f).append("\n"));
            }
            if (!status.getUntracked().isEmpty()) {
                sb.append("\nUntracked:\n");
                status.getUntracked().forEach(f -> sb.append("  ? ").append(f).append("\n"));
            }
            if (status.isClean()) {
                sb.append("\nWorking tree clean.\n");
            }
            return sb.toString();
        } catch (IOException | GitAPIException e) {
            return "ERROR: " + e.getMessage();
        }
    }

    @Tool("Stage and commit all changes.")
    public String commitChanges(
            @P("Descriptive commit message") String message) {
        try {
            Repository repo = new FileRepositoryBuilder()
                    .setGitDir(projectRoot.resolve(".git").toFile())
                    .build();
            Git git = new Git(repo);

            git.add().addFilepattern(".").call();
            git.commit().setMessage("[aicoder] " + message).call();

            return "SUCCESS: Committed with message: [aicoder] " + message;
        } catch (IOException | GitAPIException e) {
            return "ERROR: Failed to commit: " + e.getMessage();
        }
    }

    @Tool("Get a summary of changes (diff --stat) between a reference and HEAD.")
    public String getDiffSummary(
            @P("Git reference to diff against, e.g. 'main', 'HEAD~3', a commit SHA") String sinceRef) {
        log.info("Getting diff summary: {}..HEAD", sinceRef);
        return runGitCommand("git", "diff", "--stat", sinceRef + "..HEAD");
    }

    @Tool("Get the full diff for a specific file between a reference and HEAD.")
    public String getDiffForFile(
            @P("Git reference, e.g. 'main'") String sinceRef,
            @P("File path relative to project root") String filePath) {
        log.info("Getting diff for file: {} (since {})", filePath, sinceRef);
        String diff = runGitCommand("git", "diff", sinceRef + "..HEAD", "--", filePath);
        if (diff.isBlank()) {
            return "No changes in " + filePath + " since " + sinceRef;
        }
        // Truncate very large diffs
        if (diff.length() > 8000) {
            return diff.substring(0, 8000) + "\n... (diff truncated at 8000 chars)";
        }
        return diff;
    }

    /**
     * Detect the base branch for diff-based audit.
     * If on a feature branch, finds the merge-base with main/master/develop.
     * If on main, returns null (full audit needed).
     */
    public String detectBaseBranch() {
        String currentBranch = getCurrentBranch();
        if (currentBranch == null)
            return null;

        // If on a main branch, no auto-diff baseline
        if (MAIN_BRANCHES.contains(currentBranch.toLowerCase())) {
            log.info("On main branch '{}' — full audit mode", currentBranch);
            return null;
        }

        // Try to find merge-base with main branches
        for (String mainBranch : new String[] { "main", "master", "develop" }) {
            String mergeBase = runGitCommand("git", "merge-base", mainBranch, "HEAD");
            if (!mergeBase.startsWith("ERROR") && !mergeBase.isBlank()) {
                log.info("Detected feature branch '{}', merge-base with '{}': {}",
                        currentBranch, mainBranch, mergeBase.trim());
                return mergeBase.trim();
            }
        }

        log.info("Could not detect base branch for '{}' — full audit mode", currentBranch);
        return null;
    }

    /**
     * Get the current branch name.
     */
    public String getCurrentBranch() {
        try {
            Repository repo = new FileRepositoryBuilder()
                    .setGitDir(projectRoot.resolve(".git").toFile())
                    .build();
            return repo.getBranch();
        } catch (IOException e) {
            log.error("Failed to get current branch", e);
            return null;
        }
    }

    /**
     * Get the list of changed files as a compact string.
     */
    public String getChangedFilesList(String sinceRef) {
        String result = runGitCommand("git", "diff", "--name-only", sinceRef + "..HEAD");
        if (result.startsWith("ERROR") || result.isBlank()) {
            // Also check uncommitted changes
            result = runGitCommand("git", "diff", "--name-only", sinceRef);
        }
        return result;
    }

    private String runGitCommand(String... args) {
        try {
            ProcessBuilder pb = new ProcessBuilder(args);
            pb.directory(projectRoot.toFile());
            pb.redirectErrorStream(true);

            Process process = pb.start();
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            boolean completed = process.waitFor(30, TimeUnit.SECONDS);
            if (!completed) {
                process.destroyForcibly();
                return "ERROR: Git command timed out.";
            }

            return process.exitValue() == 0 ? output.toString()
                    : "ERROR: " + output.toString();
        } catch (IOException | InterruptedException e) {
            return "ERROR: " + e.getMessage();
        }
    }

    private String sanitizeBranchName(String name) {
        return name.toLowerCase()
                .replaceAll("[^a-z0-9-]", "-")
                .replaceAll("-+", "-")
                .replaceAll("^-|-$", "");
    }
}
