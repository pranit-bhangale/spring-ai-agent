package com.pranit.agent.model;

public final class Chair {

    static final double ACCEPT_AT = 4.0;
    static final double REJECT_AT = 2.5;

    private Chair() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated.");
    }

    public static Decision decide(Panel panel) {
        double average = panel.averageScore();
        Verdict verdict = average >= ACCEPT_AT ? Verdict.ACCEPTED
                : average <= REJECT_AT ? Verdict.REJECTED : Verdict.ORGANIZER_DECIDES;
        return new Decision(verdict, panel);
    }
}
