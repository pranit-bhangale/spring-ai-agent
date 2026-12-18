package com.pranit.agent.service;

import com.pranit.agent.model.AgentRole;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ExecutorService;

@Component
public class PipelineFactory {

    private final ChatClient client;
    private final ExecutorService executor;

    public PipelineFactory(ChatClient.Builder builder, ExecutorService pipelineExecutor) {
        this.client = builder.build();
        this.executor = pipelineExecutor;
    }

    public ItemPipeline create(List<AgentRole> roles) {
        List<ReviewerAgent> reviewers = roles.stream()
                .<ReviewerAgent>map(role -> new LlmReviewerAgent(client, role))
                .toList();
        return new PanelPipeline(reviewers, new LlmChairAggregator(client), executor);
    }
}