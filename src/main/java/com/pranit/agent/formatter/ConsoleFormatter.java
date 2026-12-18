package com.pranit.agent.formatter;

public final class ConsoleFormatter {

    private static final String RESET = "\u001B[0m";
    private static final String BOLD = "\u001B[1m";

    private static final String RED = "\u001B[31m";
    private static final String GREEN = "\u001B[32m";
    private static final String YELLOW = "\u001B[33m";
    private static final String BLUE = "\u001B[34m";
    private static final String CYAN = "\u001B[36m";
    private static final String GRAY = "\u001B[90m";

    private ConsoleFormatter() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated.");
    }

    public static String title(String text) {
        return BOLD + CYAN + "\n" + text + RESET;
    }

    public static String success(String text) {
        return GREEN + text + RESET;
    }

    public static String error(String text) {
        return RED + text + RESET;
    }

    public static String warning(String text) {
        return YELLOW + text + RESET;
    }

    public static String info(String text) {
        return BLUE + text + RESET;
    }

    public static String muted(String text) {
        return GRAY + text + RESET;
    }

    public static String bold(String text) {
        return BOLD + text + RESET;
    }

    public static String divider() {
        return GRAY + "─".repeat(55) + RESET;
    }
}
