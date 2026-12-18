package com.pranit.agent.model;

public record AgentRole(String name, String question) {
    public AgentRole {
        if (name.isBlank()) throw new IllegalArgumentException("role name is blank");
        if (question.isBlank()) throw new IllegalArgumentException("role question is blank");
        name = name.strip();
        question = question.strip();
    }
}