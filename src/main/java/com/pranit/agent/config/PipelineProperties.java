package com.pranit.agent.config;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "pipeline")
public record PipelineProperties(
        @DefaultValue("8") int maxConcurrency,
        @DefaultValue(".checkpoints") String checkpointDir,
        @DefaultValue("1000") int maxRows,
        @Nullable String jdbcUsername,
        @Nullable String jdbcPassword) {

    public PipelineProperties {
        if (maxConcurrency < 1) throw new IllegalArgumentException("pipeline.max-concurrency must be >= 1");
        if (maxRows < 1) throw new IllegalArgumentException("pipeline.max-rows must be >= 1");
    }
}