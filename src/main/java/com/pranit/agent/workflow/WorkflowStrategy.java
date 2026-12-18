package com.pranit.agent.workflow;

import com.pranit.agent.model.AgentReport;
import com.pranit.agent.model.AgentRequest;
import com.pranit.agent.model.AgentRole;
import com.pranit.agent.model.ExecutionMode;
import org.springframework.ai.agent.Agent;

import java.util.List;

/** Strategy contract for assembling a Spring AI {@link Agent} graph for a given {@link ExecutionMode}. */
public interface WorkflowStrategy<T> {

    /** Returns the execution mode implemented by this strategy. */
    ExecutionMode mode();

    /** Builds a configured top-level graph agent for the given reviewer roles and HITL setting. */
    Agent<AgentRequest<T>, AgentReport> buildAgent(List<AgentRole> reviewerRoles, boolean requireHumanApproval);
}
