package com.pranit.agent.model;

/** Final or paused decision assigned by the Synthesizer or a human reviewer. */
public enum Outcome {
    ACCEPT,
    REJECT,
    ABORTED,
    PENDING_HUMAN;

    /** Returns {@code true} when no further human approval is required. */
    public boolean isFinal() {
        return this != PENDING_HUMAN;
    }
}
