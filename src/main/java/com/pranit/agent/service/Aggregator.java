package com.pranit.agent.service;

import com.pranit.agent.model.Item;
import com.pranit.agent.model.Review;
import com.pranit.agent.model.Verdict;

import java.util.List;

public interface Aggregator {
    Verdict aggregate(Item item, List<Review> reviews);
}
