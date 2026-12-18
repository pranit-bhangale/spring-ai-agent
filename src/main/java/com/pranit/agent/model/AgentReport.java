package com.pranit.agent.model;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/** Unified report produced by the agent graph, grouping all structured stage output records. */
@Builder(toBuilder = true)
public record AgentReport(
        String runId,
        ExecutionMode mode,
        String question,
        String dataSourceDescription,
        int itemCount,
        Understanding understanding,
        @Nullable DataTriage triage,
        ExecutionPlan plan,
        List<Review> reviews,
        String answer,
        Verdict verdict,
        @Nullable String humanNote
) {

    public AgentReport {
        Objects.requireNonNull(runId, "runId");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(question, "question");
        Objects.requireNonNull(dataSourceDescription, "dataSourceDescription");
        Objects.requireNonNull(understanding, "understanding");
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(reviews, "reviews");
        Objects.requireNonNull(verdict, "verdict");
        reviews = List.copyOf(reviews);
        answer = answer.strip();
    }

    /** Returns a copy of this report finalized with the operator's HITL decision. */
    public AgentReport withHumanDecision(HumanDecision decision) {
        return toBuilder()
                .verdict(verdict.withOutcome(decision.outcome()))
                .humanNote(decision.note())
                .build();
    }

    /** Output of the Understand stage capturing intent, scope, entities, and ambiguities. */
    @Builder
    public record Understanding(
            @Nullable String intent,
            @Nullable String scope,
            @Nullable List<String> keyEntities,
            @Nullable List<String> ambiguities
    ) {
        public Understanding {
            intent = intent == null ? "" : intent.strip();
            scope = scope == null ? "" : scope.strip();
            keyEntities = keyEntities == null ? List.of() : List.copyOf(keyEntities);
            ambiguities = ambiguities == null ? List.of() : List.copyOf(ambiguities);
        }
    }

    /** Output of the parallel Data Triage stage summarizing relevance, gaps, and risk signals. */
    @Builder
    public record DataTriage(
            int relevantItemCount,
            @Nullable List<String> notableObservations,
            @Nullable List<String> dataGaps,
            @Nullable List<String> riskSignals
    ) {
        public DataTriage {
            relevantItemCount = Math.max(0, relevantItemCount);
            notableObservations = notableObservations == null ? List.of() : List.copyOf(notableObservations);
            dataGaps = dataGaps == null ? List.of() : List.copyOf(dataGaps);
            riskSignals = riskSignals == null ? List.of() : List.copyOf(riskSignals);
        }
    }

    /** Output of the Plan stage defining strategy, ordered steps, and review criteria. */
    @Builder
    public record ExecutionPlan(
            @Nullable String strategy,
            @Nullable List<String> steps,
            @Nullable List<String> reviewCriteria,
            @Nullable String synthesisGuidance
    ) {
        public ExecutionPlan {
            strategy = strategy == null ? "" : strategy.strip();
            steps = steps == null ? List.of() : List.copyOf(steps);
            reviewCriteria = reviewCriteria == null ? List.of() : List.copyOf(reviewCriteria);
            synthesisGuidance = synthesisGuidance == null ? "" : synthesisGuidance.strip();
        }
    }

    /** Standardized 1–10 evaluation returned by each parallel reviewer agent. */
    @Builder(toBuilder = true)
    public record Review(
            @Nullable String role,
            int score,
            @Nullable String strength,
            @Nullable String concern,
            @Nullable String comment
    ) {
        public Review {
            role = (role == null || role.isBlank()) ? "unknown" : role.strip();
            score = Math.clamp(score, 1, 10);
            strength = strength == null ? "" : strength.strip();
            concern = concern == null ? "" : concern.strip();
            comment = comment == null ? "" : comment.strip();
        }

        /** Returns a copy of this review tagged with the configured role name. */
        public Review withRole(String newRole) {
            return toBuilder().role(newRole).build();
        }
    }

    /** Aggregated verdict decision and average panel score. */
    @Builder(toBuilder = true)
    public record Verdict(Outcome outcome, double averageScore, @Nullable String summary) {
        public Verdict {
            Objects.requireNonNull(outcome, "outcome must not be null");
            summary = summary == null ? "" : summary.strip();
        }

        /** Returns a copy of this verdict with a new {@link Outcome}. */
        public Verdict withOutcome(Outcome newOutcome) {
            return toBuilder().outcome(newOutcome).build();
        }
    }

    /** Operator decision supplied when resuming or aborting a paused HITL workflow. */
    @Builder
    public record HumanDecision(Outcome outcome, @Nullable String note) {
        public HumanDecision {
            Objects.requireNonNull(outcome, "outcome must not be null");
            if (!outcome.isFinal()) {
                throw new IllegalArgumentException("Human decision must be ACCEPT, REJECT, or ABORTED");
            }
            note = note == null ? "" : note.strip();
        }
    }
}
