package com.pranit.agent.cli;

import com.pranit.agent.config.AgentProperties;
import com.pranit.agent.model.AgentReport;
import com.pranit.agent.model.AgentReport.HumanDecision;
import com.pranit.agent.model.AgentReport.Review;
import com.pranit.agent.model.AgentRequest;
import com.pranit.agent.model.AgentRole;
import com.pranit.agent.model.ExecutionMode;
import com.pranit.agent.model.Item;
import com.pranit.agent.model.Outcome;
import com.pranit.agent.model.WorkflowOutcome;
import com.pranit.agent.source.DataSourceRegistry;
import com.pranit.agent.source.DataSourceRegistry.LoadedBatch;
import com.pranit.agent.workflow.WorkflowOrchestrator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Colored one-shot and interactive CLI runner supporting parallel data loading, Q&A, and inline HITL approval.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "agent.cli.enabled", havingValue = "true", matchIfMissing = true)
public class AgentCliRunner implements ApplicationRunner {

    private final AgentProperties properties;
    private final DataSourceRegistry<Item> dataSourceRegistry;
    private final WorkflowOrchestrator<Item> orchestrator;

    private static boolean isExitCommand(String input) {
        return ":quit".equalsIgnoreCase(input)
                || ":exit".equalsIgnoreCase(input)
                || ":q".equalsIgnoreCase(input);
    }

    private static @Nullable String readLine(BufferedReader reader) {
        try {
            return reader.readLine();
        } catch (IOException e) {
            return null;
        }
    }

    private static Optional<String> opt(ApplicationArguments args, String name) {
        return Optional.ofNullable(args.getOptionValues(name)).flatMap(v -> v.stream().findFirst());
    }

    private static String newRunId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    @Override
    public void run(ApplicationArguments args) {
        if (args.containsOption("help")) {
            printUsage();
            return;
        }
        ExecutionMode mode = opt(args, "mode")
                .map(m -> ExecutionMode.valueOf(m.strip().toUpperCase(Locale.ROOT)))
                .orElse(properties.executionMode());
        List<AgentRole> roles = AgentRole.parseList(
                opt(args, "agents").orElse(null),
                properties.reviewers() == null ? List.of() : properties.reviewers()
        );
        if (args.containsOption("accept")
                || args.containsOption("reject")
                || args.containsOption("abort")) {
            runResumeCommand(args, mode, roles);
            return;
        }
        Optional<String> question = opt(args, "question");
        String dataSpec = opt(args, "data")
                .or(() -> Optional.ofNullable(properties.dataSource().spec()))
                .orElse("");
        if (question.isPresent()) {
            if (dataSpec.isBlank()) {
                printUsage();
                return;
            }
            runOneShot(question.get(), dataSpec, opt(args, "item").orElse(null), mode, roles,
                    args.containsOption("hitl"), opt(args, "run").orElse(null));
            return;
        }
        runInteractive(dataSpec, mode, roles, args.containsOption("hitl"));
    }

    private void runResumeCommand(ApplicationArguments args, ExecutionMode mode, List<AgentRole> roles) {
        Optional<String> runId = opt(args, "run");
        if (runId.isEmpty()) {
            log.error("{}", AnsiTheme.error("Resume requires --run=<runId>"));
            printUsage();
            return;
        }
        Outcome outcome = args.containsOption("abort")
                ? Outcome.ABORTED : args.containsOption("reject")
                ? Outcome.REJECT : Outcome.ACCEPT;
        String note = opt(args, "note").orElse("");
        present(orchestrator.resume(runId.get(), mode, roles, HumanDecision.builder()
                .outcome(outcome)
                .note(note)
                .build()
        ));
    }

    private void runOneShot(
            String question, String dataSpec,
            @Nullable String itemFilter, ExecutionMode mode,
            List<AgentRole> roles, boolean hitl,
            @Nullable String explicitRunId
    ) {
        DataSourceRegistry.LoadedBatch<Item> batch = loadItems(dataSpec, itemFilter);
        if (batch == null) return;
        String runId = explicitRunId != null ? explicitRunId : newRunId();
        log.info("{} {}  {} {}  {} {} ({} items)",
                AnsiTheme.info("Run:"), AnsiTheme.bold(runId),
                AnsiTheme.info("Mode:"), AnsiTheme.accent(mode.name()),
                AnsiTheme.info("Source:"), batch.description(), batch.items().size());
        AgentRequest<Item> request = AgentRequest.<Item>builder()
                .question(question).items(batch.items()).metadata(Map.of("dataSource", batch.description())).build();
        present(orchestrator.execute(runId, mode, request, roles, hitl));
    }

    private void runInteractive(
            String initialSpec, ExecutionMode initialMode,
            List<AgentRole> roles, boolean initialHitl
    ) {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        ExecutionMode mode = initialMode;
        boolean hitl = initialHitl;
        String activeSpec = initialSpec;
        LoadedBatch<Item> batch = activeSpec.isBlank() ? null : loadItems(activeSpec, null);
        printBanner(mode, hitl, batch, roles);
        while (true) {
            System.out.print(AnsiTheme.title("\nask> "));
            String line = readLine(reader);
            if (line == null) break;
            String input = line.strip();
            if (input.isEmpty()) continue;
            if (input.startsWith(":")) {
                if (isExitCommand(input)) {
                    log.info("{}", AnsiTheme.muted("Goodbye."));
                    break;
                }
                if (input.startsWith(":mode ")) {
                    try {
                        mode = ExecutionMode.valueOf(input.substring(6).strip().toUpperCase(Locale.ROOT));
                        log.info("{}", AnsiTheme.success("Mode switched to " + mode));
                    } catch (IllegalArgumentException e) {
                        log.error("{}", AnsiTheme.error("Use :mode STAGED or :mode SIMULTANEOUS"));
                    }
                } else if (input.startsWith(":hitl ")) {
                    hitl = "on".equalsIgnoreCase(input.substring(6).strip());
                    log.info("{}", AnsiTheme.success("HITL approval: " + (hitl ? "ON" : "OFF")));
                } else if (input.startsWith(":data ")) {
                    activeSpec = input.substring(6).strip();
                    LoadedBatch<Item> loaded = loadItems(activeSpec, null);
                    if (loaded != null) {
                        batch = loaded;
                        log.info("{}", AnsiTheme.success("Loaded " + batch.items().size() + " items from " + batch.description()));
                    }
                } else if (":items".equalsIgnoreCase(input)) {
                    if (batch == null) log.warn("{}", AnsiTheme.warn("No data loaded yet. Use :data <spec>"));
                    else
                        batch.items()
                                .stream()
                                .limit(10)
                                .forEach(i -> log.info("  {} {}", AnsiTheme.muted(i.id()), i.fields()));
                } else if (":help".equalsIgnoreCase(input)) {
                    printInteractiveHelp();
                }
                continue;
            }
            if (batch == null) {
                log.warn("{}", AnsiTheme.warn("Load data first with :data <spec>"));
                continue;
            }
            String runId = newRunId();
            AgentRequest<Item> request = AgentRequest.<Item>builder()
                    .question(input)
                    .items(batch.items())
                    .metadata(Map.of("dataSource", batch.description()))
                    .build();
            WorkflowOutcome outcome = orchestrator.execute(runId, mode, request, roles, hitl);
            present(outcome);
            if (outcome instanceof WorkflowOutcome.Paused paused) {
                HumanDecision decision = promptHitl(reader, paused.runId());
                present(orchestrator.resume(paused.runId(), mode, roles, decision));
            }
        }
    }

    private HumanDecision promptHitl(BufferedReader reader, String runId) {
        while (true) {
            System.out.print(AnsiTheme.warn("\nHITL Gate [" + runId + "] - [a]llow / [r]eject / a[b]ort > "));
            String choice = readLine(reader);
            if (choice == null) return HumanDecision.builder().outcome(Outcome.ABORTED).note("EOF received").build();
            Outcome outcome = switch (choice.strip().toLowerCase(Locale.ROOT)) {
                case "a", "allow", "accept" -> Outcome.ACCEPT;
                case "r", "reject" -> Outcome.REJECT;
                case "b", "abort", "q" -> Outcome.ABORTED;
                default -> null;
            };
            if (outcome != null) {
                System.out.print(AnsiTheme.muted("Optional note > "));
                String note = readLine(reader);
                return HumanDecision.builder().outcome(outcome).note(note == null ? "" : note).build();
            }
            log.error("{}", AnsiTheme.error("Enter 'a' (allow), 'r' (reject), or 'b' (abort)."));
        }
    }

    private @Nullable LoadedBatch<Item> loadItems(String spec, @Nullable String itemFilter) {
        try {
            LoadedBatch<Item> batch = dataSourceRegistry.loadParallel(spec);
            List<Item> filtered = itemFilter == null
                    ? batch.items() : batch.items()
                    .stream()
                    .filter(i -> itemFilter.equals(i.id()))
                    .toList();
            if (filtered.isEmpty()) {
                log.warn("{}", AnsiTheme.warn("No items matched in " + batch.description()));
                return null;
            }
            return LoadedBatch.<Item>builder().description(batch.description()).items(filtered).build();
        } catch (RuntimeException e) {
            log.error("{}", AnsiTheme.error("Failed to load data source: " + e.getMessage()));
            return null;
        }
    }

    private void present(WorkflowOutcome outcome) {
        switch (outcome) {
            case WorkflowOutcome.Completed c -> printReport(c.report(), AnsiTheme.success("COMPLETED"));
            case WorkflowOutcome.Paused p -> {
                log.warn("\n{}", AnsiTheme.warn("=== WORKFLOW PAUSED FOR HITL APPROVAL ==="));
                log.warn("Run: {} | Node: {}", AnsiTheme.bold(p.runId()), AnsiTheme.accent(p.interruptPath()));
                if (p.pendingReport() != null) printReport(p.pendingReport(), AnsiTheme.warn("PENDING_HUMAN"));
                log.info("{}", AnsiTheme.muted("Resume via: --run=" + p.runId() + " --accept|--reject|--abort [--note=\"...\"]"));
            }
            case WorkflowOutcome.Failed f ->
                    log.error("\n[{}] {} {}", AnsiTheme.bold(f.runId()), AnsiTheme.error("FAILED:"), f.reason());
        }
    }

    private void printReport(AgentReport report, String badge) {
        log.info("\n{} [{}] {}",
                AnsiTheme.title("=== AGENT REPORT"), badge, AnsiTheme.muted("run=" + report.runId() + " mode=" + report.mode()));
        log.info("{} {}", AnsiTheme.info("Question:"), report.question());
        log.info("{} {} ({} items)", AnsiTheme.info("Source:  "), report.dataSourceDescription(), report.itemCount());
        log.info("\n{}", AnsiTheme.accent("> Understanding"));
        log.info("  Intent: {}\n  Scope:  {}", report.understanding().intent(), report.understanding().scope());
        if (report.triage() != null) {
            log.info("\n{}", AnsiTheme.accent("> Data Triage (parallel)"));
            log.info("  Relevant Items: {}", report.triage().relevantItemCount());
            if (report.triage().riskSignals() != null && !report.triage().riskSignals().isEmpty()) {
                log.info("  Risks: {}", String.join("; ", report.triage().riskSignals()));
            }
        }
        log.info("\n{}", AnsiTheme.accent("> Execution Plan"));
        log.info("  Strategy: {}", report.plan().strategy());
        if (report.plan().steps() != null) report.plan().steps().forEach(s -> log.info("  - {}", s));
        log.info("\n{}", AnsiTheme.accent("> Parallel Reviews"));
        for (Review r : report.reviews()) {
            String score = r.score() >= 7
                    ? AnsiTheme.success(r.score() + "/10") : r.score() >= 5
                    ? AnsiTheme.warn(r.score() + "/10") : AnsiTheme.error(r.score() + "/10");
            log.info("  [{}] {}  + {}  - {}",
                    AnsiTheme.bold(r.role() == null ? "unknown" : r.role()), score, r.strength(), r.concern());
        }
        log.info("\n{}", AnsiTheme.title("> Answer"));
        log.info("{}", report.answer());
        String verdictColor = switch (report.verdict().outcome()) {
            case ACCEPT -> AnsiTheme.success("ACCEPT");
            case PENDING_HUMAN -> AnsiTheme.warn("PENDING_HUMAN");
            case REJECT -> AnsiTheme.error("REJECT");
            case ABORTED -> AnsiTheme.error("ABORTED");
        };
        log.info("\n{} {} {}\n{}",
                AnsiTheme.bold("Verdict:"), verdictColor,
                AnsiTheme.muted(String.format("(avg %.1f/10)", report.verdict().averageScore())),
                report.verdict().summary());
        if (report.humanNote() != null && !report.humanNote().isBlank()) {
            log.info("{}", AnsiTheme.muted("Human Note: " + report.humanNote()));
        }
    }

    private void printBanner(
            ExecutionMode mode, boolean hitl,
            @Nullable LoadedBatch<Item> batch,
            List<AgentRole> roles
    ) {
        log.info("{}", AnsiTheme.title("+----------------------------------------------+"));
        log.info("{}", AnsiTheme.title("|        Spring AI Agent - Interactive         |"));
        log.info("{}", AnsiTheme.title("+----------------------------------------------+"));
        log.info("  Mode: {} | HITL: {} | Reviewers: {}",
                AnsiTheme.accent(mode.name()), hitl ? AnsiTheme.warn("ON") : AnsiTheme.muted("OFF"), roles.size());
        log.info("  Data: {}",
                batch != null ? AnsiTheme.success(batch.description() + " (" + batch.items().size() + " items)")
                        : AnsiTheme.warn("none loaded"));
        printInteractiveHelp();
    }

    private void printInteractiveHelp() {
        log.info("{}", AnsiTheme.muted("  Commands: :mode STAGED|SIMULTANEOUS | :data <spec1;spec2> | :hitl on|off | :items | :quit"));
    }

    private void printUsage() {
        log.info("{}", AnsiTheme.title("Spring AI Agent CLI"));
        log.info("  (no args)                             Launch interactive Q&A shell with inline HITL");
        log.info("  --question=\"...\"                      Ask a single question and exit");
        log.info("  --data=<spec[;spec2]>                 file: | classpath: | csv: | http: | jdbc: | inline:");
        log.info("  --mode=STAGED|SIMULTANEOUS            Execution strategy (default from YAML)");
        log.info("  --agents=\"role: question; ...\"        Optional reviewer overrides");
        log.info("  --item=<id>                           Filter dataset to a single item");
        log.info("  --hitl                                Pause for human allow/reject/abort approval");
        log.info("  --run=<id> --accept|--reject|--abort  Resume or abort a checkpointed run");
        log.info("  --help                                Show this usage guide and exit");
    }
}
