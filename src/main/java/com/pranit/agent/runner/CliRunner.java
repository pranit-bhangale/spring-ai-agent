package com.pranit.agent.runner;

import com.pranit.agent.model.Item;
import com.pranit.agent.model.Outcome;
import com.pranit.agent.parser.AgentRoleParser;
import com.pranit.agent.service.ItemResult;
import com.pranit.agent.service.Orchestrator;
import com.pranit.agent.service.PipelineFactory;
import com.pranit.agent.source.DataSourceFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class CliRunner implements ApplicationRunner {

    private static final String USAGE = """
            Usage:
              --data=<source>    file:path.json | csv:path-or-url | http:https://... | jdbc:<url>?query=SELECT ... | inline:[...]
              --agents="role: question; role: question"   (optional)
              --item=<id>        process only this item
              --hitl             always pause for human approval
              --run=<runId> --item=<id> --accept|--reject    resume a paused item
            """;

    private final DataSourceFactory dataSources;
    private final PipelineFactory pipelines;
    private final Orchestrator orchestrator;

    public CliRunner(DataSourceFactory dataSources, PipelineFactory pipelines, Orchestrator orchestrator) {
        this.dataSources = dataSources;
        this.pipelines = pipelines;
        this.orchestrator = orchestrator;
    }

    private static Optional<String> opt(ApplicationArguments args, String name) {
        return Optional.ofNullable(args.getOptionValues(name)).flatMap(v -> v.stream().findFirst());
    }

    private static void print(ItemResult result) {
        switch (result) {
            case ItemResult.Success s -> System.out.printf("[%s] %s (avg %.1f) %s%n",
                    s.itemId(), s.verdict().outcome(), s.verdict().averageScore(), s.verdict().summary());
            case ItemResult.Failure f -> System.out.printf("[%s] FAILED: %s%n", f.itemId(), f.reason());
        }
    }

    @Override
    public void run(ApplicationArguments args) {
        Optional<String> itemId = opt(args, "item");

        if (args.containsOption("accept") || args.containsOption("reject")) {
            Optional<String> runId = opt(args, "run");
            if (runId.isEmpty() || itemId.isEmpty()) {
                System.out.println("Resume needs --run=<runId> and --item=<id>\n" + USAGE);
                return;
            }
            Outcome decision = args.containsOption("accept") ? Outcome.ACCEPT : Outcome.REJECT;
            print(orchestrator.resume(runId.get(), itemId.get(), decision));
            return;
        }

        Optional<String> data = opt(args, "data");
        if (data.isEmpty()) {
            System.out.println(USAGE);
            return;
        }

        var source = dataSources.create(data.get());
        List<Item> items = source.load().stream()
                .filter(i -> itemId.map(id -> id.equals(i.id())).orElse(true))
                .toList();
        if (items.isEmpty()) {
            System.out.println("No items found in " + source.describe());
            return;
        }

        var roles = AgentRoleParser.parse(opt(args, "agents").orElse(null));
        var pipeline = pipelines.create(roles);
        String runId = opt(args, "run").orElseGet(() -> UUID.randomUUID().toString().substring(0, 8));

        System.out.printf("Source: %s | items: %d | agents: %d | run: %s%n",
                source.describe(), items.size(), roles.size(), runId);

        orchestrator.processAll(runId, items, pipeline, args.containsOption("hitl"))
                .forEach(CliRunner::print);
    }
}