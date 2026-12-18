package com.pranit.agent.model;

import lombok.Builder;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Generic input envelope combining the user question, loaded dataset records, and run metadata.
 */
@Builder
public record AgentRequest<T>(String question, List<T> items, Map<String, String> metadata) {

    public AgentRequest {
        if (question.isBlank()) throw new IllegalArgumentException("question must not be blank");
        Objects.requireNonNull(items, "items must not be null");
        question = question.strip();
        items = List.copyOf(items);
        metadata = Map.copyOf(metadata);
    }

    /**
     * Creates a request without extra metadata.
     */
    public static <T> AgentRequest<T> of(String question, List<T> items) {
        return AgentRequest.<T>builder().question(question).items(items).metadata(Map.of()).build();
    }
}
