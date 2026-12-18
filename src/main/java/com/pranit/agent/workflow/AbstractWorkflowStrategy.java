package com.pranit.agent.workflow;

import com.pranit.agent.config.AgentProperties;
import com.pranit.agent.model.AgentReport;
import com.pranit.agent.model.AgentReport.DataTriage;
import com.pranit.agent.model.AgentReport.ExecutionPlan;
import com.pranit.agent.model.AgentReport.HumanDecision;
import com.pranit.agent.model.AgentReport.Review;
import com.pranit.agent.model.AgentReport.Understanding;
import com.pranit.agent.model.AgentReport.Verdict;
import com.pranit.agent.model.AgentRequest;
import com.pranit.agent.model.AgentRole;
import com.pranit.agent.model.ExecutionMode;
import com.pranit.agent.model.Outcome;
import com.pranit.agent.source.DataSource;
import com.pranit.agent.workflow.StageAgents.SynthesisOutput;
import lombok.Builder;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.checkpoint.CheckpointFeature;
import org.springframework.ai.agent.graph.GraphAgent;
import org.springframework.ai.agent.graph.GraphAgentBuilder;
import org.springframework.ai.agent.graph.builtins.AgentNodes;
import org.springframework.ai.agent.serialization.SerializableStorage;
import org.springframework.ai.graph.Graph;
import org.springframework.ai.graph.Node;
import org.springframework.core.ParameterizedTypeReference;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Template Method base class for graph-based {@link WorkflowStrategy} implementations.
 * Uses {@code @Nullable} for optional checkpointing and wires native {@link AgentNodes#interrupt} HITL gating.
 */
public abstract class AbstractWorkflowStrategy<T> implements WorkflowStrategy<T> {

    private static final SerializableStorage.Key<AgentReport> PENDING_REPORT_KEY =
            SerializableStorage.Key.of("pendingReport", AgentReport.class);

    protected final PromptFormatter<T> formatter;
    protected final Function<List<AgentRole>, StageAgents> stageAgentsSupplier;
    protected final AgentProperties properties;
    protected final @Nullable CheckpointFeature checkpointFeature;
    protected final WorkflowLogger logger;

    protected AbstractWorkflowStrategy(
            DataSource.Renderer<T> renderer,
            Function<List<AgentRole>, StageAgents> stageAgentsSupplier,
            AgentProperties properties,
            @Nullable CheckpointFeature checkpointFeature,
            WorkflowLogger logger
    ) {
        this.formatter = new PromptFormatter<>(Objects.requireNonNull(renderer, "renderer"));
        this.stageAgentsSupplier = Objects.requireNonNull(stageAgentsSupplier, "stageAgentsSupplier");
        this.properties = Objects.requireNonNull(properties, "properties");
        this.checkpointFeature = checkpointFeature;
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    @Override
    public Agent<AgentRequest<T>, AgentReport> buildAgent(List<AgentRole> reviewerRoles, boolean requireHumanApproval) {
        StageAgents stages = stageAgentsSupplier.apply(reviewerRoles);
        GraphAgent<String, List<Review>> panelAgent = ReviewPanelFactory
                .buildPanelAgent(stages.reviewers(), properties.concurrency());
        Graph<AgentRequest<T>, AgentReport> graph = buildGraph(stages, panelAgent, requireHumanApproval);
        GraphAgentBuilder<AgentRequest<T>, AgentReport> builder = GraphAgent.builder(graph)
                .name(mode().name().toLowerCase() + "-workflow-agent")
                .description("Understand / Plan / Parallel Review / Synthesize (" + mode() + ")")
                .listener(logger);
        if (checkpointFeature != null) builder.enable(checkpointFeature);
        return builder.build();
    }

    /**
     * Builds the mode-specific execution graph connecting stage nodes and optional HITL interrupt.
     */
    protected abstract Graph<AgentRequest<T>, AgentReport> buildGraph(
            StageAgents stages, GraphAgent<String, List<Review>> panelAgent, boolean requireHumanApproval
    );

    /**
     * Returns a non-null {@link ParameterizedTypeReference} for {@link AgentRequest}.
     */
    protected ParameterizedTypeReference<AgentRequest<T>> requestType() {
        return new ParameterizedTypeReference<>() {
        };
    }

    /**
     * Assembles the final {@link AgentReport} and applies configured HITL gating rules.
     */
    protected AgentReport buildReport(
            String runId, ExecutionMode mode, AgentRequest<T> request, Understanding understanding,
            @Nullable DataTriage triage, ExecutionPlan plan, List<Review> reviews,
            SynthesisOutput synthesis, boolean forceHumanApproval
    ) {
        double avgScore = reviews.stream().mapToInt(Review::score).average().orElse(0.0);
        Outcome outcome = Objects.requireNonNullElse(synthesis.outcome(), Outcome.PENDING_HUMAN);
        if (forceHumanApproval
                || (properties.hitl().enabled()
                && avgScore < properties.hitl().scoreThreshold())) outcome = Outcome.PENDING_HUMAN;
        String dataDesc = request.metadata().getOrDefault("dataSource", "<unspecified>");
        return AgentReport.builder()
                .runId(runId)
                .mode(mode)
                .question(request.question())
                .dataSourceDescription(dataDesc)
                .itemCount(request.items().size())
                .understanding(understanding)
                .triage(triage)
                .plan(plan)
                .reviews(reviews)
                .answer(Objects.requireNonNullElse(synthesis.answer(), ""))
                .verdict(Verdict.builder()
                        .outcome(outcome)
                        .averageScore(avgScore)
                        .summary(synthesis.summary())
                        .build())
                .humanNote(null)
                .build();
    }

    /**
     * Attaches the HITL {@link AgentNodes#interrupt} branch after synthesis when gating is active.
     */
    protected void attachHumanApprovalGate(
            Graph.GraphBuilder<AgentRequest<T>, AgentReport> builder,
            Node<?, AgentReport> synthesizeNode,
            boolean requireHumanApproval
    ) {
        if (!requireHumanApproval && !properties.hitl().enabled()) {
            builder.edge(synthesizeNode, builder.end);
            return;
        }
        Node<AgentReport, AgentReport> stashReport = AgentNodes.builder("stash-pending-report")
                .inputType(AgentReport.class)
                .outputType(AgentReport.class)
                .action((report, ctx) -> {
                    ctx.getStorage().set(PENDING_REPORT_KEY, report);
                    return report;
                })
                .build();
        Node<AgentReport, HumanDecision> interruptNode = AgentNodes.interrupt(
                "human-approval", AgentReport.class, HumanDecision.class, report -> report
        );
        Node<HumanDecision, AgentReport> applyDecision = AgentNodes.builder("apply-human-decision")
                .inputType(HumanDecision.class)
                .outputType(AgentReport.class)
                .action((decision, ctx) -> ctx.getStorage()
                        .get(PENDING_REPORT_KEY)
                        .withHumanDecision(decision))
                .build();
        builder.conditionalEdge(synthesizeNode, builder.end, r -> r.verdict()
                .outcome()
                .isFinal());
        builder.conditionalEdge(synthesizeNode, stashReport, r -> !r.verdict()
                .outcome()
                .isFinal());
        builder.edge(stashReport, interruptNode);
        builder.edge(interruptNode, applyDecision);
        builder.edge(applyDecision, builder.end);
    }

    sealed interface ParallelStageOutput {
        @Builder
        record Understood(Understanding value) implements ParallelStageOutput {
        }

        @Builder
        record Triaged(DataTriage value) implements ParallelStageOutput {
        }

        @Builder
        record Planned(ExecutionPlan value) implements ParallelStageOutput {
        }

        @Builder
        record Reviewed(List<Review> value) implements ParallelStageOutput {
        }
    }
}
