package com.pranit.agent.service;

import com.pranit.agent.model.Item;
import com.pranit.agent.model.Review;
import com.pranit.agent.model.Verdict;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Item -> parallel reviewers -> aggregator -> Verdict.
 */
public final class PanelPipeline implements ItemPipeline {

    private final List<ReviewerAgent> reviewers;
    private final Aggregator aggregator;
    private final Executor executor;

    public PanelPipeline(List<ReviewerAgent> reviewers, Aggregator aggregator, Executor executor) {
        if (reviewers == null || reviewers.isEmpty())
            throw new IllegalArgumentException("at least one reviewer is required");
        this.reviewers = List.copyOf(reviewers);
        this.aggregator = Objects.requireNonNull(aggregator);
        this.executor = Objects.requireNonNull(executor);
    }

    @Override
    public Verdict process(Item item) {
        Objects.requireNonNull(item, "item");
        List<CompletableFuture<Review>> futures = reviewers.stream()
                .map(r -> CompletableFuture.supplyAsync(() -> r.review(item), executor))
                .toList();
        List<Review> reviews = futures.stream().map(CompletableFuture::join).toList();
        return aggregator.aggregate(item, reviews);
    }
}
