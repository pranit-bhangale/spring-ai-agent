package com.pranit.agent.config;

import com.pranit.agent.model.AgentRole;
import com.pranit.agent.model.ExecutionMode;
import lombok.Builder;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;

/** Typed configuration properties bound from the {@code agent.*} namespace in {@code application.yaml}. */
@Builder
@ConfigurationProperties(prefix = "agent")
public record AgentProperties(
        @DefaultValue("STAGED") ExecutionMode executionMode,
        @DefaultValue DataSourceSettings dataSource,
        @DefaultValue ConcurrencySettings concurrency,
        @DefaultValue HitlSettings hitl,
        @DefaultValue CheckpointSettings checkpoint,
        @Nullable List<AgentRole> reviewers
) {

    public AgentProperties {
        if (reviewers == null || reviewers.isEmpty()) {
            reviewers = List.of(
                    AgentRole.builder()
                            .name("completeness")
                            .question("Are all important fields and evidence present to answer the question?")
                            .build(),
                    AgentRole.builder()
                            .name("quality")
                            .question("Is the content clear, accurate, and aligned with the user's goal?")
                            .build(),
                    AgentRole.builder()
                            .name("risk")
                            .question("Are there risks, gaps, contradictions, or suspicious patterns in the data?")
                            .build()
            );
        } else {
            reviewers = List.copyOf(reviewers);
        }
    }

    /** Data source default spec, row limit, and JDBC credentials. */
    @Builder
    public record DataSourceSettings(
            @Nullable String spec,
            @DefaultValue("1000") int maxRows,
            @DefaultValue JdbcSettings jdbc
    ) {
        public DataSourceSettings {
            if (maxRows < 1) {
                throw new IllegalArgumentException("agent.data-source.max-rows must be >= 1");
            }
        }
    }

    /** Optional credentials for read-only JDBC sources. */
    @Builder
    public record JdbcSettings(@Nullable String username, @Nullable String password) {
    }

    /** Parallel branch timeout and minimum quorum settings for {@code SelectionPolicy}. */
    @Builder
    public record ConcurrencySettings(
            @DefaultValue("30s") Duration branchTimeout,
            @DefaultValue("0") int minSuccessfulBranches
    ) {
        public ConcurrencySettings {
            if (branchTimeout.isNegative() || branchTimeout.isZero()) {
                throw new IllegalArgumentException("agent.concurrency.branch-timeout must be positive");
            }
            if (minSuccessfulBranches < 0) {
                throw new IllegalArgumentException("agent.concurrency.min-successful-branches must be >= 0");
            }
        }
    }

    /** Human-in-the-loop gating options for pausing low-confidence or forced runs. */
    @Builder
    public record HitlSettings(@DefaultValue("false") boolean enabled, @DefaultValue("6.0") double scoreThreshold) {
    }

    /** Backing checkpoint storage strategy. */
    public enum CheckpointType {
        FILE, MEMORY, NONE
    }

    /** Checkpoint store type and directory location for {@link CheckpointType#FILE}. */
    @Builder
    public record CheckpointSettings(@DefaultValue("FILE") CheckpointType type, @DefaultValue(".checkpoints") String dir) {
    }
}
