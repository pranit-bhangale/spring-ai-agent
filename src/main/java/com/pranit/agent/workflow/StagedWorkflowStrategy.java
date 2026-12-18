package com.pranit.agent.workflow;

import com.pranit.agent.config.AgentProperties;
import com.pranit.agent.model.AgentReport;
import com.pranit.agent.model.AgentReport.DataTriage;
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
 * {@link ExecutionMode#STAGED} workflow:
 * {@code (Understand || DataTriage) -> Plan -> Parallel Review Panel -> Synthesize -> [HITL]}.
 */
public class StagedWorkflowStrategy<T> extends AbstractWorkflowStrategy<T> {

    public StagedWorkflowStrategy(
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
        var analysisType = new ParameterizedTypeReference<AnalysisState<T>>() {
        };
        var plannedType = new ParameterizedTypeReference<PlannedState<T>>() {
        };
        var reviewedType = new ParameterizedTypeReference<ReviewedState<T>>() {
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
        Node<AgentRequest<T>, ParallelStageOutput> triageBranch = AgentNodes.builder("data-triage")
                .inputType(requestType())
                .outputType(ParallelStageOutput.class)
                .action((req, ctx) ->
                        ParallelStageOutput.Triaged.builder()
                                .value(stages.triageAgent()
                                        .nestedResult(formatter.formatRequest(req), ctx, "data-triage", ExecutionContextPropagation.FORKED)
                                        .output())
                                .build())
                .build();
        Node<AgentRequest<T>, AnalysisState<T>> stage1 = AgentNodes.builder("stage1-understand-and-triage")
                .inputType(requestType())
                .outputType(analysisType)
                .action((req, ctx) -> {
                    List<ParallelStageOutput> outputs = AgentNodes.parallel(
                            "understand-and-triage-fanout",
                            List.of(understandBranch, triageBranch),
                            SelectionPolicy.<ParallelStageOutput>all().withTimeout(properties.concurrency().branchTimeout()),
                            ExecutionContextPropagation.FORKED
                    ).execute(req, ctx);
                    Understanding understanding = null;
                    DataTriage triage = null;
                    for (ParallelStageOutput o : outputs) {
                        switch (o) {
                            case ParallelStageOutput.Understood u -> understanding = u.value();
                            case ParallelStageOutput.Triaged t -> triage = t.value();
                            default -> {
                            }
                        }
                    }
                    return AnalysisState.<T>builder()
                            .request(req)
                            .understanding(Objects.requireNonNull(understanding, "understand stage returned null"))
                            .triage(triage)
                            .build();
                })
                .build();
        Node<AnalysisState<T>, PlannedState<T>> planNode = AgentNodes.builder("plan")
                .inputType(analysisType)
                .outputType(plannedType)
                .action((state, ctx) -> {
                    ExecutionPlan plan = stages.planAgent()
                            .nestedResult(formatter.formatForPlan(state.request(), state.understanding(), state.triage()),
                                    ctx, "plan", ExecutionContextPropagation.DELEGATED)
                            .output();
                    return PlannedState.<T>builder()
                            .request(state.request())
                            .understanding(state.understanding())
                            .triage(state.triage())
                            .plan(plan)
                            .build();
                })
                .build();
        Node<PlannedState<T>, ReviewedState<T>> reviewNode = AgentNodes.builder("stage2-parallel-review")
                .inputType(plannedType)
                .outputType(reviewedType)
                .action((state, ctx) -> {
                    List<Review> reviews = panelAgent
                            .nestedResult(formatter.formatForReview(state.request(), state.understanding(), state.plan()),
                                    ctx, "review-panel", ExecutionContextPropagation.FORKED)
                            .output();
                    return ReviewedState.<T>builder()
                            .request(state.request())
                            .understanding(state.understanding())
                            .triage(state.triage())
                            .plan(state.plan())
                            .reviews(reviews)
                            .build();
                })
                .build();
        Node<ReviewedState<T>, AgentReport> synthesizeNode = AgentNodes.builder("synthesize")
                .inputType(reviewedType)
                .outputType(AgentReport.class)
                .action((state, ctx) -> {
                    SynthesisOutput synthesis = stages.synthesizeAgent()
                            .nestedResult(formatter.formatForSynthesis(
                                            state.request(), state.understanding(), state.triage(), state.plan(), state.reviews()),
                                    ctx, "synthesize", ExecutionContextPropagation.DELEGATED)
                            .output();
                    return buildReport(ctx.getRunId().runId(), mode(), state.request(), state.understanding(),
                            state.triage(), state.plan(), state.reviews(), synthesis, requireHumanApproval);
                })
                .build();
        return Graph.builder()
                .inputType(requestType())
                .outputType(AgentReport.class)
                .build(b -> {
                    b.edge(b.start, stage1);
                    b.edge(stage1, planNode);
                    b.edge(planNode, reviewNode);
                    b.edge(reviewNode, synthesizeNode);
                    attachHumanApprovalGate(b, synthesizeNode, requireHumanApproval);
                });
    }

    @Override
    public ExecutionMode mode() {
        return ExecutionMode.STAGED;
    }

    @Builder
    record AnalysisState<T>(AgentRequest<T> request, Understanding understanding, @Nullable DataTriage triage) {
    }

    @Builder
    record PlannedState<T>(
            AgentRequest<T> request,
            Understanding understanding,
            @Nullable DataTriage triage,
            ExecutionPlan plan
    ) {
    }

    @Builder
    record ReviewedState<T>(
            AgentRequest<T> request,
            Understanding understanding,
            @Nullable DataTriage triage,
            ExecutionPlan plan,
            List<Review> reviews
    ) {
    }
}
