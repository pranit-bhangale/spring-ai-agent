package com.pranit.agent.model;

import org.jspecify.annotations.Nullable;

public record Review(@Nullable String role, int score, @Nullable String comment) {

    public Review {
        role = (role == null || role.isBlank()) ? "unknown" : role;
        comment = comment == null ? "" : comment;
        score = Math.clamp(score, 1, 10);
    }
}
