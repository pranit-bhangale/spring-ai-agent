package com.pranit.agent.cli;

/** Minimal ANSI color palette for CLI output and workflow logs, respecting {@code NO_COLOR}. */
public final class AnsiTheme {

    private static final boolean ENABLED = System.getenv("NO_COLOR") == null
            && !"never".equalsIgnoreCase(System.getProperty("spring.output.ansi.enabled", "detect"));

    private static final String RESET = "\u001B[0m";
    private static final String BOLD = "\u001B[1m";
    private static final String DIM = "\u001B[2m";
    private static final String CYAN = "\u001B[36m";
    private static final String GREEN = "\u001B[32m";
    private static final String YELLOW = "\u001B[33m";
    private static final String RED = "\u001B[31m";
    private static final String MAGENTA = "\u001B[35m";
    private static final String BLUE = "\u001B[34m";

    private AnsiTheme() {
    }

    /** Formats text in bold cyan for headings and titles. */
    public static String title(String text) {
        return style(BOLD + CYAN, text);
    }

    /** Formats text in green for successful states and strengths. */
    public static String success(String text) {
        return style(GREEN, text);
    }

    /** Formats text in yellow for HITL pauses, warnings, and pending states. */
    public static String warn(String text) {
        return style(YELLOW, text);
    }

    /** Formats text in red for failures, rejections, and abort notices. */
    public static String error(String text) {
        return style(RED, text);
    }

    /** Formats text in magenta for agent stage labels and modes. */
    public static String accent(String text) {
        return style(MAGENTA, text);
    }

    /** Formats text in blue for metadata and prompts. */
    public static String info(String text) {
        return style(BLUE, text);
    }

    /** Formats secondary text in dim style. */
    public static String muted(String text) {
        return style(DIM, text);
    }

    /** Formats emphasized text in bold. */
    public static String bold(String text) {
        return style(BOLD, text);
    }

    private static String style(String code, String text) {
        return ENABLED ? code + text + RESET : text;
    }
}
