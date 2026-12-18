package com.pranit.agent.service;

import com.pranit.agent.config.PipelineProperties;
import com.pranit.agent.model.Item;
import com.pranit.agent.model.Outcome;
import com.pranit.agent.model.Verdict;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;

@Service
public class Orchestrator {

    private final ExecutorService executor;
    private final CheckpointRepository checkpoints;
    private final int maxConcurrency;

    public Orchestrator(ExecutorService pipelineExecutor, CheckpointRepository checkpoints, PipelineProperties props) {
        this.executor = pipelineExecutor;
        this.checkpoints = checkpoints;
        this.maxConcurrency = props.maxConcurrency();
    }

    /**
     * Runs every item in its own virtual thread; a semaphore bounds concurrent LLM load.
     */
    public List<ItemResult> processAll(String runId, List<Item> items, ItemPipeline pipeline, boolean requireHuman) {
        Objects.requireNonNull(runId);
        Objects.requireNonNull(pipeline);
        Semaphore permits = new Semaphore(maxConcurrency);

        List<CompletableFuture<ItemResult>> futures = items.stream()
                .map(item -> CompletableFuture.supplyAsync(() -> {
                    try {
                        permits.acquire();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return (ItemResult) new ItemResult.Failure(item.id(), "interrupted");
                    }
                    try {
                        return processOne(runId, item, pipeline, requireHuman);
                    } finally {
                        permits.release();
                    }
                }, executor))
                .toList();

        return futures.stream().map(CompletableFuture::join).toList();
    }

    private ItemResult processOne(String runId, Item item, ItemPipeline pipeline, boolean requireHuman) {
        try {
            Verdict verdict = pipeline.process(item);
            if (requireHuman || verdict.outcome() == Outcome.PENDING_HUMAN) {
                verdict = verdict.withOutcome(Outcome.PENDING_HUMAN);
                checkpoints.save(runId, verdict);
            }
            return new ItemResult.Success(item.id(), verdict);
        } catch (RuntimeException e) {
            Throwable cause = (e instanceof CompletionException && e.getCause() != null) ? e.getCause() : e;
            return new ItemResult.Failure(item.id(), cause.getClass().getSimpleName() + ": " + cause.getMessage());
        }
    }

    /**
     * Resume a paused (HITL) item with the human's decision.
     */
    public ItemResult resume(String runId, String itemId, Outcome decision) {
        if (decision == null || !decision.isFinal()) {
            throw new IllegalArgumentException("decision must be ACCEPT or REJECT");
        }
        Optional<Verdict> paused = checkpoints.find(runId, itemId);
        if (paused.isEmpty()) {
            return new ItemResult.Failure(itemId, "No paused run found for run=" + runId + " item=" + itemId);
        }
        Verdict finalVerdict = paused.get().withOutcome(decision);
        checkpoints.delete(runId, itemId);
        return new ItemResult.Success(itemId, finalVerdict);
    }
}
