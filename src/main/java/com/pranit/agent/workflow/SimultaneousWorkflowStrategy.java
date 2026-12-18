package com.pranit.agent.workflow;

import com.pranit.agent.config.AgentProperties;
import com.pranit.agent.model.AgentReport;
import com.pranit.agent.model.AgentReport.ExecutionPlan;
import com.pranit.agent.model.AgentReport.Review;
import com.pranit.agent.model.AgentReport.Understanding;
import com.pranit.agent.model.AgentRequest;
import com.pranit.agent.model.AgentRole;
import com.pranit.agent.model.ExecutionMode;
import com.pranit.agent.source.DataSource;
import com.pranit.agent.workflow.StageAgents.SynthesisOutput;
import lombok.Builder;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.agent.ExecutionContextPropagation;
import org.springframework.ai.agent.SelectionPolicy;
import org.springframework.ai.agent.checkpoint.CheckpointFeature;
import org.springframework.ai.agent.graph.GraphAgent;
import org.springframework.ai.agent.graph.builtins.AgentNodes;
import org.springframework.ai.graph.Graph;
import org.springframework.ai.graph.Node;
import org.springframework.core.ParameterizedTypeReference;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * {@link ExecutionMode#SIMULTANEOUS} workflow:
 * {@code (Understand || Plan || Parallel Review Panel) -> Synthesize -> [HITL]}.
 */
public class SimultaneousWorkflowStrategy<T> extends AbstractWorkflowStrategy<T> {

    public SimultaneousWorkflowStrategy(
            DataSource.Renderer<T> renderer,
            Function<List<AgentRole>, StageAgents> stageAgentsSupplier,
            AgentProperties properties,
            @Nullable CheckpointFeature checkpointFeature,
            WorkflowLogger logger
    ) {
        super(renderer, stageAgentsSupplier, properties, checkpointFeature, logger);
    }

    @Override
    protected Graph<AgentRequest<T>, AgentReport> buildGraph(
            StageAgents stages, GraphAgent<String, List<Review>> panelAgent, boolean requireHumanApproval
    ) {
        var stateType = new ParameterizedTypeReference<SimultaneousState<T>>() {
        };
        Node<AgentRequest<T>, ParallelStageOutput> understandBranch = AgentNodes.builder("understand")
                .inputType(requestType())
                .outputType(ParallelStageOutput.class)
                .action((req, ctx) ->
                        ParallelStageOutput.Understood.builder()
                                .value(stages.understandAgent()
                                        .nestedResult(formatter.formatRequest(req), ctx, "understand", ExecutionContextPropagation.FORKED)
                                        .output())
                                .build())
                .build();
        Node<AgentRequest<T>, ParallelStageOutput> planBranch = AgentNodes.builder("plan")
                .inputType(requestType())
                .outputType(ParallelStageOutput.class)
                .action((req, ctx) ->
                        ParallelStageOutput.Planned.builder()
                                .value(stages.planAgent()
                                        .nestedResult(formatter.formatRequest(req), ctx, "plan", ExecutionContextPropagation.FORKED)
                                        .output())
                                .build())
                .build();
        Node<AgentRequest<T>, ParallelStageOutput> reviewBranch = AgentNodes.builder("review-panel")
                .inputType(requestType())
                .outputType(ParallelStageOutput.class)
                .action((req, ctx) ->
                        ParallelStageOutput.Reviewed.builder()
                                .value(panelAgent
                                        .nestedResult(formatter.formatRequest(req), ctx, "review-panel", ExecutionContextPropagation.FORKED)
                                        .output())
                                .build())
                .build();
        Node<AgentRequest<T>, List<ParallelStageOutput>> fanout = AgentNodes.parallel(
                "simultaneous-understand-plan-review",
                List.of(understandBranch, planBranch, reviewBranch),
                SelectionPolicy.<ParallelStageOutput>all().withTimeout(properties.concurrency().branchTimeout()),
                ExecutionContextPropagation.FORKED
        );
        Node<AgentRequest<T>, SimultaneousState<T>> parallelStage = AgentNodes.builder("simultaneous-stage")
                .inputType(requestType())
                .outputType(stateType)
                .action((req, ctx) -> {
                    List<ParallelStageOutput> outputs = fanout.execute(req, ctx);
                    Understanding understanding = null;
                    ExecutionPlan plan = null;
                    List<Review> reviews = List.of();
                    for (ParallelStageOutput o : outputs) {
                        switch (o) {
                            case ParallelStageOutput.Understood u -> understanding = u.value();
                            case ParallelStageOutput.Planned p -> plan = p.value();
                            case ParallelStageOutput.Reviewed r -> reviews = r.value();
                            default -> {
                            }
                        }
                    }
                    return SimultaneousState.<T>builder()
                            .request(req)
                            .understanding(Objects.requireNonNull(understanding, "understand stage returned null"))
                            .plan(Objects.requireNonNull(plan, "plan stage returned null"))
                            .reviews(reviews)
                            .build();
                })
                .build();
        Node<SimultaneousState<T>, AgentReport> synthesizeNode = AgentNodes.builder("synthesize")
                .inputType(stateType)
                .outputType(AgentReport.class)
                .action((state, ctx) -> {
                    SynthesisOutput synthesis = stages.synthesizeAgent()
                            .nestedResult(formatter.formatForSynthesis(
                                            state.request(), state.understanding(), null, state.plan(), state.reviews()),
                                    ctx, "synthesize", ExecutionContextPropagation.DELEGATED)
                            .output();
                    return buildReport(ctx.getRunId().runId(), mode(), state.request(), state.understanding(),
                            null, state.plan(), state.reviews(), synthesis, requireHumanApproval);
                })
                .build();
        return Graph.builder()
                .inputType(requestType())
                .outputType(AgentReport.class)
                .build(b -> {
                    b.edge(b.start, parallelStage);
                    b.edge(parallelStage, synthesizeNode);
                    attachHumanApprovalGate(b, synthesizeNode, requireHumanApproval);
                });
    }

    @Override
    public ExecutionMode mode() {
        return ExecutionMode.SIMULTANEOUS;
    }

    @Builder
    record SimultaneousState<T>(
            AgentRequest<T> request,
            Understanding understanding,
            ExecutionPlan plan,
            List<Review> reviews
    ) {
    }
}
