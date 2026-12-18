package com.pranit.agent.model;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** Sealed result representing a completed, paused (HITL), or failed workflow run. */
public sealed interface WorkflowOutcome {

    /** Returns the run identifier associated with this outcome. */
    String runId();

    /** Workflow finished and produced a final {@link AgentReport}. */
    @Builder
    record Completed(String runId, AgentReport report) implements WorkflowOutcome {
    }

    /** Workflow paused at an interrupt node and is awaiting a human decision. */
    @Builder
    record Paused(String runId, @Nullable AgentReport pendingReport, String interruptPath) implements WorkflowOutcome {
    }

    /** Workflow failed before completing. */
    @Builder
    record Failed(String runId, String reason) implements WorkflowOutcome {
    }
}
