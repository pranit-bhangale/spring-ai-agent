package com.pranit.agent.model;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;

public record Verdict(
        String itemId,
        List<Review> reviews,
        double averageScore,
        Outcome outcome,
        @Nullable String summary
) {
    public Verdict {
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(outcome, "outcome");
        reviews = List.copyOf(reviews);
        summary = summary == null ? "" : summary;
    }

    public Verdict withOutcome(Outcome newOutcome) {
        return new Verdict(itemId, reviews, averageScore, newOutcome, summary);
    }
}
