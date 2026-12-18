package com.pranit.agent.repository;

import com.pranit.agent.model.Verdict;

import java.util.Optional;

public interface CheckpointRepository {
    void save(String runId, Verdict verdict);

    Optional<Verdict> find(String runId, String itemId);

    void delete(String runId, String itemId);
}