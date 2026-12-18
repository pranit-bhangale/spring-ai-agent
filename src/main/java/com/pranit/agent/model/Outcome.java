package com.pranit.agent.model;

public enum Outcome {
    ACCEPT, REJECT, PENDING_HUMAN;

    public boolean isFinal() {
        return this != PENDING_HUMAN;
    }
}
