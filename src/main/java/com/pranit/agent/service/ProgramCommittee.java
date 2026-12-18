package com.pranit.agent.service;

import com.pranit.agent.model.*;
import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.SelectionPolicy;
import org.springframework.ai.agent.checkpoint.CheckpointFeature;
import org.springframework.ai.agent.checkpoint.CheckpointStore;
import org.springframework.ai.agent.checkpoint.FileCheckpointStore;
import org.springframework.ai.agent.graph.GraphAgent;
import org.springframework.ai.agent.graph.builtins.AgentNodes;
import org.springframework.ai.graph.Graph;
import org.springframework.ai.graph.Node;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.File;
import java.util.List;

@Configuration
public class ProgramCommittee {

    @Bean
    CheckpointStore checkpointStore() {
        return new FileCheckpointStore(new File("checkpoints"));
    }

    @Bean
    Agent<Talk, Verdict> committee(
            Agent<String, Review> trackFitReviewer,
            Agent<String, Review> audienceReviewer,
            Agent<String, Review> titleReviewer,
            CheckpointStore checkpointStore
    ) {
        Node<String, List<Review>> panel = AgentNodes.parallel("panel",
                List.of(AgentNodes.subAgent("trackFit", trackFitReviewer),
                        AgentNodes.subAgent("audience", audienceReviewer),
                        AgentNodes.subAgent("title", titleReviewer)),
                SelectionPolicy.all()
        );
        Node<Panel, Decision> chair = AgentNodes.builder("chair")
                .inputType(Panel.class)
                .outputType(Decision.class)
                .action(Chair::decide)
                .build();
        Node<Decision, Verdict> organizer = AgentNodes.interrupt(
                "organizer", Decision.class, Verdict.class, decision -> decision
        );
        Graph<Talk, Verdict> graph = Graph.builder()
                .inputType(Talk.class)
                .outputType(Verdict.class)
                .build(g -> g
                        .transformingEdge(g.start, panel, Talk::toPrompt)
                        .transformingEdge(panel, chair, reviews -> Panel.builder()
                                .trackFit(reviews.getFirst())
                                .audience(reviews.get(1))
                                .title(reviews.get(2))
                                .build())
                        .conditionalEdge(chair, organizer, decision ->
                                decision.verdict() == Verdict.ORGANIZER_DECIDES)
                        .transformingEdge(chair, g.end, Decision::verdict)
                        .edge(organizer, g.end));

        return GraphAgent.builder(graph).enable(new CheckpointFeature(checkpointStore)).build();
    }

}