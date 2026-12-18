package com.pranit.agent.model;

import lombok.Builder;

@Builder
public record Review(int score, String strength, String concern) {
}