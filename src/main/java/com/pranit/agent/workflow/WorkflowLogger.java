package com.pranit.agent.workflow;

import com.pranit.agent.cli.AnsiTheme;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.agent.InteractionRequiredException;
import org.springframework.ai.agent.graph.NodeEvent;
import org.springframework.ai.agent.graph.NodeListener;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Colored {@link NodeListener} logging parallel stage overlap, virtual thread IDs, HITL pauses, and durations. */
@Slf4j
public class WorkflowLogger implements NodeListener {

    private final Map<String, Instant> startTimes = new ConcurrentHashMap<>();

    @Override
    public void onNodeStarted(NodeEvent.NodeStartedEvent event) {
        if (isSentinel(event.node())) return;
        startTimes.put(event.path(), Instant.now());
        Thread thread = Thread.currentThread();
        String label = thread.getName().isBlank() ? "virtual-" + thread.threadId() : thread.getName();
        log.info("  {} {} {}", AnsiTheme.info("> START"), AnsiTheme.bold(event.node()), AnsiTheme.muted("(" + label + ")"));
    }

    @Override
    public void onNodeCompleted(NodeEvent.NodeCompletedEvent event) {
        if (isSentinel(event.node())) return;
        Instant started = startTimes.remove(event.path());
        long ms = started != null ? Duration.between(started, Instant.now()).toMillis() : -1;
        log.info("  {} {} {}", AnsiTheme.success("+ DONE "), event.node(), AnsiTheme.muted("(" + ms + " ms)"));
    }

    @Override
    public void onNodeFailed(NodeEvent.NodeFailedEvent event) {
        if (isSentinel(event.node())) return;
        startTimes.remove(event.path());
        if (event.error() instanceof InteractionRequiredException) {
            log.info("  {} {} {}", AnsiTheme.warn("|| PAUSE"), event.node(), AnsiTheme.muted("(awaiting HITL)"));
            return;
        }
        log.warn("  {} {} : {}", AnsiTheme.error("x FAIL "), event.node(), event.error().getMessage());
    }

    private static boolean isSentinel(String name) {
        return "__start__".equals(name) || "__end__".equals(name);
    }
}
