package com.pranit.agent.workflow;

import com.pranit.agent.model.AgentReport;
import com.pranit.agent.model.AgentReport.HumanDecision;
import com.pranit.agent.model.AgentRequest;
import com.pranit.agent.model.AgentRole;
import com.pranit.agent.model.ExecutionMode;
import com.pranit.agent.model.Outcome;
import com.pranit.agent.model.WorkflowOutcome;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.AgentRunResult;
import org.springframework.ai.agent.InteractionRequiredException;
import org.springframework.ai.agent.RunIdentification;
import org.springframework.ai.agent.checkpoint.CheckpointStore;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Coordinates sync, virtual-thread {@link CompletableFuture} async, and checkpointed HITL resume runs.
 */
public final class WorkflowOrchestrator<T> {

    private final Map<ExecutionMode, WorkflowStrategy<T>> strategies;
    private final @Nullable CheckpointStore checkpointStore;
    private final Executor executor;

    public WorkflowOrchestrator(
            List<WorkflowStrategy<T>> strategies,
            @Nullable CheckpointStore checkpointStore,
            Executor executor
    ) {
        this.strategies = new EnumMap<>(ExecutionMode.class);
        for (WorkflowStrategy<T> strategy : strategies) {
            this.strategies.put(strategy.mode(), strategy);
        }
        this.checkpointStore = checkpointStore;
        this.executor = Objects.requireNonNull(executor, "executor");
    }

    /**
     * Runs multiple independent requests concurrently on virtual threads and collects results in order.
     */
    public List<WorkflowOutcome> executeBatch(
            ExecutionMode mode, List<AgentRequest<T>> requests,
            List<AgentRole> reviewerRoles, boolean requireHumanApproval
    ) {
        List<CompletableFuture<WorkflowOutcome>> futures = new ArrayList<>(requests.size());
        for (int i = 0; i < requests.size(); i++) {
            futures.add(executeAsync("batch-" + (i + 1), mode, requests.get(i), reviewerRoles, requireHumanApproval));
        }
        return futures.stream().map(CompletableFuture::join).toList();
    }

    /**
     * Executes a workflow asynchronously on the virtual-thread executor using {@link CompletableFuture}.
     */
    public CompletableFuture<WorkflowOutcome> executeAsync(
            String runId, ExecutionMode mode, AgentRequest<T> request,
            List<AgentRole> reviewerRoles, boolean requireHumanApproval
    ) {
        return CompletableFuture.supplyAsync(
                () -> execute(runId, mode, request, reviewerRoles, requireHumanApproval), executor
        );
    }

    /**
     * Executes the selected workflow synchronously and returns a sealed {@link WorkflowOutcome}.
     */
    public WorkflowOutcome execute(
            String runId, ExecutionMode mode, AgentRequest<T> request,
            List<AgentRole> reviewerRoles, boolean requireHumanApproval
    ) {
        Agent<AgentRequest<T>, AgentReport> agent = requireStrategy(mode).buildAgent(reviewerRoles, requireHumanApproval);
        RunIdentification identification = new RunIdentification(runId, runId);
        try {
            AgentRunResult<AgentReport> result = agent.result(request, identification);
            return WorkflowOutcome.Completed.builder().runId(runId).report(result.output()).build();
        } catch (InteractionRequiredException e) {
            AgentReport pending = e.getPayload() instanceof AgentReport report ? report : null;
            return WorkflowOutcome.Paused.builder().runId(runId).pendingReport(pending).interruptPath(e.getPath()).build();
        } catch (RuntimeException e) {
            Throwable cause = rootCause(e);
            return WorkflowOutcome.Failed.builder()
                    .runId(runId)
                    .reason(cause.getClass().getSimpleName() + ": " + cause.getMessage())
                    .build();
        }
    }

    private WorkflowStrategy<T> requireStrategy(ExecutionMode mode) {
        WorkflowStrategy<T> strategy = strategies.get(mode);
        if (strategy == null) throw new IllegalArgumentException("No WorkflowStrategy registered for mode: " + mode);
        return strategy;
    }

    private static Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    /**
     * Resumes a checkpointed HITL run with an allow/reject decision, or deletes the checkpoint when aborted.
     */
    public WorkflowOutcome resume(
            String runId, ExecutionMode mode, List<AgentRole> reviewerRoles, HumanDecision decision
    ) {
        if (checkpointStore == null) {
            return WorkflowOutcome.Failed.builder()
                    .runId(runId)
                    .reason("Checkpointing is disabled (agent.checkpoint.type=NONE)")
                    .build();
        }
        RunIdentification identification = new RunIdentification(runId, runId);
        if (checkpointStore.getLatestSnapshot(identification) == null) {
            return WorkflowOutcome.Failed.builder()
                    .runId(runId)
                    .reason("No checkpoint found for runId=" + runId)
                    .build();
        }
        if (decision.outcome() == Outcome.ABORTED) {
            checkpointStore.delete(identification);
            return WorkflowOutcome.Failed.builder()
                    .runId(runId)
                    .reason("Run aborted by operator" + (decision.note() == null || decision.note().isBlank() ? "" : ": " + decision.note()))
                    .build();
        }
        Agent<AgentRequest<T>, AgentReport> agent = requireStrategy(mode).buildAgent(reviewerRoles, true);
        try {
            AgentRunResult<AgentReport> result = agent.resumeResult(identification, decision);
            return WorkflowOutcome.Completed.builder().runId(runId).report(result.output()).build();
        } catch (RuntimeException e) {
            Throwable cause = rootCause(e);
            return WorkflowOutcome.Failed.builder()
                    .runId(runId)
                    .reason(cause.getClass().getSimpleName() + ": " + cause.getMessage())
                    .build();
        }
    }
}
