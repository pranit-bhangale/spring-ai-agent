package com.pranit.agent.service;

import com.pranit.agent.model.Verdict;

public sealed interface ItemResult {
    String itemId();

    record Success(String itemId, Verdict verdict) implements ItemResult {
    }

    record Failure(String itemId, String reason) implements ItemResult {
    }
}