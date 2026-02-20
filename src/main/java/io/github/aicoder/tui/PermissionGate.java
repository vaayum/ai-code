package io.github.aicoder.tui;

import org.jline.reader.LineReader;

/**
 * Permission gate for file modifications.
 * In interactive mode, asks "Allow write to X? [y/n]" before any edit.
 * In batch mode (non-interactive), always allows.
 */
public class PermissionGate {

    private final boolean interactive;
    private final LineReader lineReader;
    private boolean autoApprove = false;

    /**
     * Create a permission gate.
     * 
     * @param interactive true for interactive mode (prompts user)
     * @param lineReader  JLine reader for user input (null in batch mode)
     */
    public PermissionGate(boolean interactive, LineReader lineReader) {
        this.interactive = interactive;
        this.lineReader = lineReader;
    }

    /** Batch mode — always allows */
    public static PermissionGate batchMode() {
        return new PermissionGate(false, null);
    }

    /**
     * Request permission to modify a file.
     * Returns true if the user approves (or if in batch/auto-approve mode).
     */
    public boolean requestPermission(String action, String filePath, String details) {
        if (!interactive || autoApprove) {
            return true;
        }

        System.out.println();
        TerminalRenderer.status(TerminalRenderer.ICON_WARN,
                TerminalRenderer.YELLOW + TerminalRenderer.BOLD + action + TerminalRenderer.RESET);
        System.out.println("    File: " + TerminalRenderer.CYAN + filePath + TerminalRenderer.RESET);

        if (details != null && !details.isBlank()) {
            // Show a compact preview
            String[] lines = details.split("\n");
            int show = Math.min(lines.length, 5);
            for (int i = 0; i < show; i++) {
                System.out.println("    " + TerminalRenderer.DIM + lines[i] + TerminalRenderer.RESET);
            }
            if (lines.length > show) {
                System.out.println("    " + TerminalRenderer.DIM + "... (" + (lines.length - show) + " more lines)"
                        + TerminalRenderer.RESET);
            }
        }

        System.out.println();

        try {
            String response = lineReader.readLine(
                    TerminalRenderer.YELLOW + "  Allow? " +
                            TerminalRenderer.DIM + "[y/n/a(ll)]" +
                            TerminalRenderer.RESET + " > ");

            String answer = response.trim().toLowerCase();
            if (answer.equals("a") || answer.equals("all")) {
                autoApprove = true;
                TerminalRenderer.success("Auto-approving all subsequent changes.");
                return true;
            }
            return answer.equals("y") || answer.equals("yes");
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isInteractive() {
        return interactive;
    }

    /**
     * Request permission to modify a file, showing a colored unified diff.
     * Used by FileTools.updateFile to show the user exactly what will change.
     */
    public boolean requestPermissionWithDiff(String action, String filePath,
            String oldContent, String newContent) {
        if (!interactive || autoApprove) {
            return true;
        }

        System.out.println();
        TerminalRenderer.status(TerminalRenderer.ICON_WARN,
                TerminalRenderer.YELLOW + TerminalRenderer.BOLD + action + TerminalRenderer.RESET);

        // Show the unified diff
        TerminalRenderer.renderUnifiedDiff(filePath, oldContent, newContent);

        try {
            String response = lineReader.readLine(
                    TerminalRenderer.YELLOW + "  Allow? " +
                            TerminalRenderer.DIM + "[y/n/a(ll)]" +
                            TerminalRenderer.RESET + " > ");

            String answer = response.trim().toLowerCase();
            if (answer.equals("a") || answer.equals("all")) {
                autoApprove = true;
                TerminalRenderer.success("Auto-approving all subsequent changes.");
                return true;
            }
            return answer.equals("y") || answer.equals("yes");
        } catch (Exception e) {
            return false;
        }
    }
}
