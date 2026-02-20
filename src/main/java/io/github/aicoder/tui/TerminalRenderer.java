package io.github.aicoder.tui;

/**
 * Rich terminal renderer with ANSI colors, spinners, and formatted output.
 * Provides Claude Code-like visual experience in the terminal.
 */
public class TerminalRenderer {

    // ANSI colors
    public static final String RESET = "\033[0m";
    public static final String BOLD = "\033[1m";
    public static final String DIM = "\033[2m";
    public static final String ITALIC = "\033[3m";

    public static final String RED = "\033[31m";
    public static final String GREEN = "\033[32m";
    public static final String YELLOW = "\033[33m";
    public static final String BLUE = "\033[34m";
    public static final String MAGENTA = "\033[35m";
    public static final String CYAN = "\033[36m";
    public static final String WHITE = "\033[37m";

    public static final String BG_DARK = "\033[48;5;236m";

    // Icons
    public static final String ICON_READ = "📖";
    public static final String ICON_SEARCH = "🔍";
    public static final String ICON_EDIT = "✏️";
    public static final String ICON_CREATE = "📝";
    public static final String ICON_BUILD = "🔨";
    public static final String ICON_TEST = "🧪";
    public static final String ICON_GIT = "🔀";
    public static final String ICON_THINK = "💭";
    public static final String ICON_SUCCESS = "✅";
    public static final String ICON_ERROR = "❌";
    public static final String ICON_WARN = "⚠️";
    public static final String ICON_MEMORY = "🧠";
    public static final String ICON_AGENT = "🤖";

    public static void printBanner() {
        System.out.println();
        System.out.println(CYAN + BOLD +
                "     █████╗ ██╗ ██████╗ ██████╗ ██████╗ ███████╗██████╗ " + RESET);
        System.out.println(CYAN +
                "    ██╔══██╗██║██╔════╝██╔═══██╗██╔══██╗██╔════╝██╔══██╗" + RESET);
        System.out.println(CYAN + BOLD +
                "    ███████║██║██║     ██║   ██║██║  ██║█████╗  ██████╔╝" + RESET);
        System.out.println(CYAN +
                "    ██╔══██║██║██║     ██║   ██║██║  ██║██╔══╝  ██╔══██╗" + RESET);
        System.out.println(CYAN + BOLD +
                "    ██║  ██║██║╚██████╗╚██████╔╝██████╔╝███████╗██║  ██║" + RESET);
        System.out.println(CYAN +
                "    ╚═╝  ╚═╝╚═╝ ╚═════╝ ╚═════╝ ╚═════╝ ╚══════╝╚═╝  ╚═╝" + RESET);
        System.out.println();
        System.out.println(DIM + "    Autonomous Headless Coding Agent v1.0 — Interactive Mode" + RESET);
        System.out.println();
    }

    /** Print a tool action (e.g., "📖 Reading PaymentService.java...") */
    public static void toolAction(String icon, String action) {
        System.out.println(" " + icon + " " + DIM + action + RESET);
    }

    /** Print agent thinking */
    public static void thinking(String thought) {
        System.out.println(" " + ICON_THINK + " " + ITALIC + DIM + thought + RESET);
    }

    /** Print a diff block */
    public static void diffBlock(String filePath, String oldContent, String newContent) {
        System.out.println();
        System.out.println(" " + BOLD + "Proposed change to " + CYAN + filePath + RESET + ":");
        System.out.println(" " + DIM + "┌" + "─".repeat(58) + "┐" + RESET);

        if (oldContent != null) {
            for (String line : oldContent.split("\n")) {
                System.out.println(" " + DIM + "│" + RESET + RED + "  - " + line + RESET +
                        padTo(line, 54) + DIM + "│" + RESET);
            }
        }
        if (newContent != null) {
            for (String line : newContent.split("\n")) {
                System.out.println(" " + DIM + "│" + RESET + GREEN + "  + " + line + RESET +
                        padTo(line, 54) + DIM + "│" + RESET);
            }
        }

        System.out.println(" " + DIM + "└" + "─".repeat(58) + "┘" + RESET);
        System.out.println();
    }

    /** Print a code block */
    public static void codeBlock(String language, String code) {
        System.out.println(" " + DIM + "```" + language + RESET);
        for (String line : code.split("\n")) {
            System.out.println(" " + BG_DARK + "  " + line + RESET);
        }
        System.out.println(" " + DIM + "```" + RESET);
    }

    /** Print status line */
    public static void status(String icon, String message) {
        System.out.println(" " + icon + " " + message);
    }

    /** Print section header */
    public static void section(String title) {
        System.out.println();
        System.out.println(
                " " + BOLD + YELLOW + "══ " + title + " " + "═".repeat(Math.max(1, 50 - title.length())) + RESET);
    }

    /** Print agent response text with basic markdown formatting */
    public static void agentResponse(String text) {
        // Simple markdown: **bold** → BOLD, `code` → CYAN
        String formatted = text
                .replaceAll("\\*\\*(.+?)\\*\\*", BOLD + "$1" + RESET)
                .replaceAll("`(.+?)`", CYAN + "$1" + RESET);

        for (String line : formatted.split("\n")) {
            System.out.println("  " + line);
        }
    }

    /** Print error */
    public static void error(String message) {
        System.out.println(" " + ICON_ERROR + " " + RED + message + RESET);
    }

    /** Print success */
    public static void success(String message) {
        System.out.println(" " + ICON_SUCCESS + " " + GREEN + message + RESET);
    }

    /** Print the prompt */
    public static String prompt() {
        return BOLD + GREEN + " > " + RESET;
    }

    /**
     * Render a unified diff between old and new content with colored output.
     * Shows context lines, red deletions, green additions, with line numbers.
     */
    public static void renderUnifiedDiff(String filePath, String oldContent, String newContent) {
        System.out.println();
        System.out.println(" " + BOLD + "─── Diff: " + CYAN + filePath + RESET + BOLD + " ───" + RESET);

        String[] oldLines = oldContent.split("\n", -1);
        String[] newLines = newContent.split("\n", -1);

        int contextRadius = 3;
        int removals = 0, additions = 0;

        // First pass: mark changed regions using LCS-style comparison
        // Simple approach: find matching/changed lines
        int[][] dp = new int[oldLines.length + 1][newLines.length + 1];
        for (int i = 1; i <= oldLines.length; i++) {
            for (int j = 1; j <= newLines.length; j++) {
                if (oldLines[i - 1].equals(newLines[j - 1])) {
                    dp[i][j] = dp[i - 1][j - 1] + 1;
                } else {
                    dp[i][j] = Math.max(dp[i - 1][j], dp[i][j - 1]);
                }
            }
        }

        // Backtrack to find the diff
        java.util.List<String> diffLines = new java.util.ArrayList<>();
        int i = oldLines.length, j = newLines.length;
        java.util.ArrayDeque<String> stack = new java.util.ArrayDeque<>();

        while (i > 0 || j > 0) {
            if (i > 0 && j > 0 && oldLines[i - 1].equals(newLines[j - 1])) {
                stack.push(" " + oldLines[i - 1]);
                i--;
                j--;
            } else if (j > 0 && (i == 0 || dp[i][j - 1] >= dp[i - 1][j])) {
                stack.push("+" + newLines[j - 1]);
                additions++;
                j--;
            } else {
                stack.push("-" + oldLines[i - 1]);
                removals++;
                i--;
            }
        }

        // Convert stack to list
        while (!stack.isEmpty()) {
            diffLines.add(stack.pop());
        }

        // Print with context collapsing (skip unchanged regions > 2*contextRadius)
        int lastPrinted = -1;
        for (int idx = 0; idx < diffLines.size(); idx++) {
            String line = diffLines.get(idx);
            boolean isChange = line.startsWith("+") || line.startsWith("-");

            if (isChange) {
                // Print context before if gap
                int contextStart = Math.max(lastPrinted + 1, idx - contextRadius);
                if (contextStart > lastPrinted + 1 && lastPrinted >= 0) {
                    System.out.println("   " + DIM + "  ···" + RESET);
                }
                for (int c = contextStart; c < idx; c++) {
                    if (diffLines.get(c).startsWith(" ")) {
                        System.out.println("   " + DIM + diffLines.get(c) + RESET);
                    }
                }

                // Print the change
                if (line.startsWith("+")) {
                    System.out.println("   " + GREEN + BOLD + "+" + RESET + GREEN + line.substring(1) + RESET);
                } else {
                    System.out.println("   " + RED + BOLD + "-" + RESET + RED + line.substring(1) + RESET);
                }
                lastPrinted = idx;

                // Print trailing context
                int contextEnd = Math.min(diffLines.size(), idx + contextRadius + 1);
                for (int c = idx + 1; c < contextEnd; c++) {
                    if (diffLines.get(c).startsWith(" ")) {
                        System.out.println("   " + DIM + diffLines.get(c) + RESET);
                        lastPrinted = c;
                    } else {
                        break; // next change, will be printed in main loop
                    }
                }
            }
        }

        System.out.println();
        System.out.println(" " + DIM + "  " + GREEN + "+" + additions + " additions" + RESET
                + DIM + "  " + RED + "-" + removals + " removals" + RESET);
        System.out.println();
    }

    private static String padTo(String s, int width) {
        int pad = width - s.length();
        return pad > 0 ? " ".repeat(pad) : "";
    }
}
