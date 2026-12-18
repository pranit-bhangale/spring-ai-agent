package com.pranit.agent.model;

import lombok.Builder;

@Builder
public record Decision(Verdict verdict, Panel panel) {
}
