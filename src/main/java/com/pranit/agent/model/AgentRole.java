package com.pranit.agent.model;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Defines a parallel reviewer persona and the single evaluation question it answers.
 */
@Builder
public record AgentRole(String name, String question) {

    public AgentRole {
        if (name.isBlank()) throw new IllegalArgumentException("role name must not be blank");
        if (question.isBlank()) throw new IllegalArgumentException("role question must not be blank");
        name = name.strip();
        question = question.strip();
    }

    /**
     * Parses CLI overrides in the form {@code "role: question; role: question"}, falling back when blank.
     */
    public static List<AgentRole> parseList(@Nullable String spec, List<AgentRole> fallback) {
        if (spec == null || spec.isBlank()) return List.copyOf(fallback);
        List<AgentRole> roles = new ArrayList<>();
        for (String part : spec.split("[;\\n]")) {
            String trimmed = part.strip();
            if (trimmed.isEmpty()) continue;
            int colon = trimmed.indexOf(':');
            if (colon > 0 && colon < trimmed.length() - 1) {
                roles.add(AgentRole.builder()
                        .name(trimmed.substring(0, colon))
                        .question(trimmed.substring(colon + 1))
                        .build());
            } else {
                roles.add(AgentRole.builder()
                        .name(trimmed)
                        .question("Evaluate the data and answer from the perspective of: " + trimmed)
                        .build());
            }
        }
        return roles.isEmpty() ? List.copyOf(fallback) : List.copyOf(roles);
    }
}
