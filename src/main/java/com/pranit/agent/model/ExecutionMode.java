package com.pranit.agent.model;

/** Controls concurrency across the Understand, Plan, and Review stages. */
public enum ExecutionMode {
    /** Runs (Understand || Triage) -> Plan -> Parallel Review -> Synthesize. */
    STAGED,
    /** Runs (Understand || Plan || Parallel Review) simultaneously, then Synthesize. */
    SIMULTANEOUS
}
