package com.pranit.agent.service;

import com.pranit.agent.model.Item;
import com.pranit.agent.model.Verdict;

/**
 * Seam for the whole per-item flow. A GraphAgent-based adapter can implement this later.
 */
public interface ItemPipeline {
    Verdict process(Item item);
}
