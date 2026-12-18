package com.pranit.agent.model;

import lombok.Builder;

@Builder
public record Panel(Review trackFit, Review audience, Review title) {

    public double averageScore() {
        return (trackFit.score() + audience.score() + title.score()) / 3.0;
    }

}