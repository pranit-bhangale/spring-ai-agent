package com.pranit.agent.workflow;

import com.pranit.agent.config.AgentProperties;
import com.pranit.agent.model.AgentReport.Review;
import com.pranit.agent.workflow.StageAgents.NamedReviewer;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.AgentRun;
import org.springframework.ai.agent.AgentRunResult;
import org.springframework.ai.agent.ExecutionContext;
import org.springframework.ai.agent.ExecutionContextPropagation;
import org.springframework.ai.agent.RunIdentification;
import org.springframework.ai.agent.SelectionPolicy;
import org.springframework.ai.agent.graph.GraphAgent;
import org.springframework.ai.agent.graph.builtins.AgentNodes;
import org.springframework.ai.graph.Graph;
import org.springframework.ai.graph.Node;
import org.springframework.core.ParameterizedTypeReference;

import java.util.List;

/**
 * Composes reviewer agents into a single parallel {@link GraphAgent} backed by {@link AgentNodes#parallel}.
 */
public final class ReviewPanelFactory {

    private static final ParameterizedTypeReference<List<Review>> REVIEW_LIST_TYPE = new ParameterizedTypeReference<>() {
    };

    private ReviewPanelFactory() {
    }

    /**
     * Builds a parallel review panel graph agent respecting the configured timeout and quorum policy.
     */
    public static GraphAgent<String, List<Review>> buildPanelAgent(
            List<NamedReviewer> reviewers, AgentProperties.ConcurrencySettings concurrency
    ) {
        List<Node<String, Review>> branches = reviewers.stream()
                .map(r -> AgentNodes.subAgent(
                        "review-" + r.roleName(),
                        new RoleNormalizingAgent(r.roleName(), r.agent()),
                        ExecutionContextPropagation.FORKED))
                .toList();
        int minBranches = concurrency.minSuccessfulBranches();
        SelectionPolicy<Review> policy = (minBranches > 0 && minBranches < reviewers.size())
                ? SelectionPolicy.atLeast(minBranches, concurrency.branchTimeout())
                : SelectionPolicy.<Review>all().withTimeout(concurrency.branchTimeout());
        Node<String, List<Review>> parallel = AgentNodes.parallel(
                "parallel-review-panel", branches, policy, ExecutionContextPropagation.FORKED
        );
        Graph<String, List<Review>> graph = Graph.builder()
                .inputType(String.class)
                .outputType(REVIEW_LIST_TYPE)
                .build(b -> b.edge(b.start, parallel).edge(parallel, b.end));
        return GraphAgent.builder(graph)
                .name("review-panel-agent")
                .description("Runs " + reviewers.size() + " reviewers concurrently")
                .build();
    }

    /**
     * Decorator ensuring each returned {@link Review} preserves its configured role name.
     */
    private record RoleNormalizingAgent(
            String roleName,
            Agent<String, Review> delegate
    ) implements Agent<String, Review> {

        @Override
        public @Nullable String getName() {
            return delegate.getName();
        }

        @Override
        public @Nullable String getDescription() {
            return delegate.getDescription();
        }

        @Override
        public ParameterizedTypeReference<String> getInputType() {
            return delegate.getInputType();
        }

        @Override
        public ParameterizedTypeReference<Review> getOutputType() {
            return delegate.getOutputType();
        }

        @Override
        public AgentRunResult<Review> result(String input, RunIdentification runId) {
            return normalize(delegate.result(input, runId));
        }

        @Override
        public AgentRun<Review> run(String input, RunIdentification runId, boolean streaming) {
            return delegate.run(input, runId, streaming);
        }

        @Override
        public AgentRunResult<Review> nestedResult(
                String input, ExecutionContext context, String name,
                ExecutionContextPropagation propagation
        ) {
            return normalize(delegate.nestedResult(input, context, name, propagation));
        }

        @Override
        public <R> AgentRunResult<Review> resumeNestedResult(
                ExecutionContext context, String name,
                ExecutionContextPropagation propagation, R resumeValue
        ) {
            return normalize(delegate.resumeNestedResult(context, name, propagation, resumeValue));
        }

        @Override
        public <R> AgentRunResult<Review> resumeResult(RunIdentification runId, R resumeValue) {
            return normalize(delegate.resumeResult(runId, resumeValue));
        }

        @Override
        public <R> AgentRun<Review> resumeRun(RunIdentification runId, R resumeValue, boolean streaming) {
            return delegate.resumeRun(runId, resumeValue, streaming);
        }

        private AgentRunResult<Review> normalize(AgentRunResult<Review> result) {
            return new AgentRunResult<>(result.runId(), result.output().withRole(roleName), result.messages(), result.usage());
        }
    }
}
