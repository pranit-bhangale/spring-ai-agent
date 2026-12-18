package com.pranit.agent.workflow;

import com.pranit.agent.config.AgentProperties;
import com.pranit.agent.model.AgentReport.DataTriage;
import com.pranit.agent.model.AgentReport.ExecutionPlan;
import com.pranit.agent.model.AgentReport.HumanDecision;
import com.pranit.agent.model.AgentReport.Review;
import com.pranit.agent.model.AgentReport.Understanding;
import com.pranit.agent.model.AgentRequest;
import com.pranit.agent.model.AgentRole;
import com.pranit.agent.model.ExecutionMode;
import com.pranit.agent.model.Item;
import com.pranit.agent.model.Outcome;
import com.pranit.agent.model.WorkflowOutcome;
import com.pranit.agent.source.DataSource;
import com.pranit.agent.workflow.StageAgents.NamedReviewer;
import com.pranit.agent.workflow.StageAgents.SynthesisOutput;
import org.junit.jupiter.api.Test;
import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.RunIdentification;
import org.springframework.ai.agent.checkpoint.CheckpointFeature;
import org.springframework.ai.agent.checkpoint.CheckpointStore;
import org.springframework.ai.agent.checkpoint.InMemoryCheckpointStore;
import org.springframework.ai.agent.graph.GraphAgent;
import org.springframework.ai.agent.graph.builtins.AgentNodes;
import org.springframework.ai.graph.Graph;
import org.springframework.ai.graph.Node;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowStrategiesTest {

    private static final List<AgentRole> ROLES = List.of(
            AgentRole.builder().name("completeness").question("Complete?").build(),
            AgentRole.builder().name("quality").question("Quality?").build()
    );

    private static final DataSource.Renderer<Item> RENDERER =
            item -> item.id() + ":" + Objects.toString(item.fields().get("title"), "");

    private static final AgentRequest<Item> SAMPLE_REQUEST = AgentRequest.<Item>builder()
            .question("Which talks are best for production Spring Boot 4?")
            .items(List.of(Item.builder().id("1").fields(Map.of("title", "Spring Boot 4 in production")).build()))
            .metadata(Map.of("dataSource", "inline:test"))
            .build();

    private static AgentProperties props() {
        return AgentProperties.builder()
                .executionMode(ExecutionMode.STAGED)
                .dataSource(AgentProperties.DataSourceSettings.builder()
                        .spec("inline:[]")
                        .maxRows(100)
                        .jdbc(AgentProperties.JdbcSettings.builder().build())
                        .build())
                .concurrency(AgentProperties.ConcurrencySettings.builder()
                        .branchTimeout(Duration.ofSeconds(10))
                        .minSuccessfulBranches(0)
                        .build())
                .hitl(AgentProperties.HitlSettings.builder().enabled(false).scoreThreshold(6.0).build())
                .checkpoint(AgentProperties.CheckpointSettings.builder()
                        .type(AgentProperties.CheckpointType.MEMORY)
                        .dir(".checkpoints")
                        .build())
                .reviewers(ROLES)
                .build();
    }

    @Test
    void stagedModeRunsUnderstandAndTriageInParallelThenPlanReviewSynthesize() {
        CountDownLatch stage1Latch = new CountDownLatch(2);
        AtomicReference<String> planPrompt = new AtomicReference<>();

        StageAgents stages = StageAgents.builder()
                .understandAgent(stub("understand", Understanding.class, p -> {
                    awaitLatch(stage1Latch);
                    return Understanding.builder()
                            .intent("Find production talks")
                            .scope("Spring Boot 4")
                            .keyEntities(List.of("Spring Boot 4"))
                            .ambiguities(List.of())
                            .build();
                }))
                .triageAgent(stub("triage", DataTriage.class, p -> {
                    awaitLatch(stage1Latch);
                    return DataTriage.builder()
                            .relevantItemCount(1)
                            .notableObservations(List.of("1 relevant talk"))
                            .dataGaps(List.of())
                            .riskSignals(List.of())
                            .build();
                }))
                .planAgent(stub("plan", ExecutionPlan.class, p -> {
                    planPrompt.set(p);
                    return ExecutionPlan.builder()
                            .strategy("Rank by relevance")
                            .steps(List.of("Filter", "Score"))
                            .reviewCriteria(List.of("Relevance"))
                            .synthesisGuidance("Summarize")
                            .build();
                }))
                .reviewers(List.of(
                        NamedReviewer.builder().roleName("completeness").agent(stub("r-comp", Review.class,
                                p -> Review.builder().score(8).strength("Clear").concern("Few items").comment("Good").build())).build(),
                        NamedReviewer.builder().roleName("quality").agent(stub("r-qual", Review.class,
                                p -> Review.builder().score(9).strength("Focused").concern("None").comment("Strong").build())).build()
                ))
                .synthesizeAgent(stub("synthesize", SynthesisOutput.class,
                        p -> SynthesisOutput.builder().answer("Talk #1 fits best.").outcome(Outcome.ACCEPT).summary("Strong consensus.").build()))
                .build();

        CheckpointStore store = new InMemoryCheckpointStore();
        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            var strategy = new StagedWorkflowStrategy<>(RENDERER, r -> stages, props(), new CheckpointFeature(store), new WorkflowLogger());
            var orchestrator = new WorkflowOrchestrator<>(List.of(strategy), store, exec);

            WorkflowOutcome outcome = orchestrator.executeAsync("run-staged-1", ExecutionMode.STAGED, SAMPLE_REQUEST, ROLES, false).join();

            assertThat(outcome).isInstanceOf(WorkflowOutcome.Completed.class);
            var report = ((WorkflowOutcome.Completed) outcome).report();
            assertThat(report.mode()).isEqualTo(ExecutionMode.STAGED);
            assertThat(report.triage()).isNotNull();
            assertThat(planPrompt.get()).contains("Find production talks").contains("1 relevant talk");
            assertThat(report.reviews()).extracting(Review::role).containsExactlyInAnyOrder("completeness", "quality");
            assertThat(report.verdict().averageScore()).isEqualTo(8.5);
        }
    }

    @Test
    void simultaneousModeRunsUnderstandPlanAndReviewConcurrently() {
        CountDownLatch allThree = new CountDownLatch(3);

        StageAgents stages = StageAgents.builder()
                .understandAgent(stub("understand", Understanding.class, p -> {
                    awaitLatch(allThree);
                    return Understanding.builder().intent("Intent").scope("Scope").keyEntities(List.of()).ambiguities(List.of()).build();
                }))
                .triageAgent(stub("triage", DataTriage.class, p -> DataTriage.builder().relevantItemCount(0).build()))
                .planAgent(stub("plan", ExecutionPlan.class, p -> {
                    awaitLatch(allThree);
                    return ExecutionPlan.builder().strategy("Concurrent plan").steps(List.of("S1")).reviewCriteria(List.of("C1")).synthesisGuidance("Combine").build();
                }))
                .reviewers(List.of(
                        NamedReviewer.builder().roleName("completeness").agent(stub("r-comp", Review.class, p -> {
                            awaitLatch(allThree);
                            return Review.builder().role("completeness").score(7).strength("Good").concern("Minor gap").comment("Ok").build();
                        })).build(),
                        NamedReviewer.builder().roleName("quality").agent(stub("r-qual", Review.class,
                                p -> Review.builder().role("quality").score(9).strength("Clear").concern("None").comment("Great").build())).build()
                ))
                .synthesizeAgent(stub("synthesize", SynthesisOutput.class,
                        p -> SynthesisOutput.builder().answer("Reconciled answer.").outcome(Outcome.ACCEPT).summary("Aligned.").build()))
                .build();

        CheckpointStore store = new InMemoryCheckpointStore();
        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            var strategy = new SimultaneousWorkflowStrategy<>(RENDERER, r -> stages, props(), new CheckpointFeature(store), new WorkflowLogger());
            var orchestrator = new WorkflowOrchestrator<>(List.of(strategy), store, exec);

            WorkflowOutcome outcome = orchestrator.execute("run-sim-1", ExecutionMode.SIMULTANEOUS, SAMPLE_REQUEST, ROLES, false);
            assertThat(outcome).isInstanceOf(WorkflowOutcome.Completed.class);
            assertThat(((WorkflowOutcome.Completed) outcome).report().triage()).isNull();
        }
    }

    @Test
    void hitlInterruptSupportsAllowAndAbortWithCheckpointCleanup() {
        StageAgents stages = StageAgents.builder()
                .understandAgent(stub("understand", Understanding.class, p -> Understanding.builder().intent("Check").scope("All").build()))
                .triageAgent(stub("triage", DataTriage.class, p -> DataTriage.builder().relevantItemCount(1).build()))
                .planAgent(stub("plan", ExecutionPlan.class, p -> ExecutionPlan.builder().strategy("Review").steps(List.of("S1")).reviewCriteria(List.of("C1")).synthesisGuidance("G1").build()))
                .reviewers(List.of(NamedReviewer.builder().roleName("risk").agent(stub("r-risk", Review.class,
                        p -> Review.builder().role("risk").score(5).strength("None").concern("Needs review").comment("Ambiguous").build())).build()))
                .synthesizeAgent(stub("synthesize", SynthesisOutput.class,
                        p -> SynthesisOutput.builder().answer("Draft answer.").outcome(Outcome.PENDING_HUMAN).summary("Awaiting approval.").build()))
                .build();

        CheckpointStore store = new InMemoryCheckpointStore();
        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            var strategy = new StagedWorkflowStrategy<>(RENDERER, r -> stages, props(), new CheckpointFeature(store), new WorkflowLogger());
            var orchestrator = new WorkflowOrchestrator<>(List.of(strategy), store, exec);

            WorkflowOutcome paused = orchestrator.execute("run-allow", ExecutionMode.STAGED, SAMPLE_REQUEST, ROLES, true);
            assertThat(paused).isInstanceOf(WorkflowOutcome.Paused.class);

            WorkflowOutcome resumed = orchestrator.resume(
                    "run-allow", ExecutionMode.STAGED, ROLES,
                    HumanDecision.builder().outcome(Outcome.ACCEPT).note("Approved").build());
            assertThat(resumed).isInstanceOf(WorkflowOutcome.Completed.class);
            assertThat(((WorkflowOutcome.Completed) resumed).report().verdict().outcome()).isEqualTo(Outcome.ACCEPT);

            WorkflowOutcome pausedAbort = orchestrator.execute("run-abort", ExecutionMode.STAGED, SAMPLE_REQUEST, ROLES, true);
            assertThat(pausedAbort).isInstanceOf(WorkflowOutcome.Paused.class);
            WorkflowOutcome aborted = orchestrator.resume(
                    "run-abort", ExecutionMode.STAGED, ROLES,
                    HumanDecision.builder().outcome(Outcome.ABORTED).note("Stop").build());
            assertThat(aborted).isInstanceOf(WorkflowOutcome.Failed.class);
            assertThat(store.getLatestSnapshot(new RunIdentification("run-abort", "run-abort"))).isNull();
        }
    }

    private static void awaitLatch(CountDownLatch latch) {
        latch.countDown();
        try {
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    private static <O> Agent<String, O> stub(String name, Class<O> outputType, Function<String, O> fn) {
        Node<String, O> node = AgentNodes.builder(name)
                .inputType(String.class)
                .outputType(outputType)
                .action((input, ctx) -> fn.apply(input))
                .build();
        Graph<String, O> graph = Graph.builder()
                .inputType(String.class)
                .outputType(outputType)
                .build(b -> b.edge(b.start, node).edge(node, b.end));
        return GraphAgent.builder(graph).name(name).description("stub-" + name).build();
    }
}
