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

    private static String padTo(String s, int width) {
        int pad = width - s.length();
        return pad > 0 ? " ".repeat(pad) : "";
    }
}
