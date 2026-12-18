package com.pranit.agent.parser;

import com.pranit.agent.model.AgentRole;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class AgentRoleParser {

    private static final List<AgentRole> DEFAULTS = List.of(
            new AgentRole("completeness", "Are all important fields present and meaningful?"),
            new AgentRole("quality", "Is the content clear, accurate and professional?"),
            new AgentRole("risk", "Is there anything risky, inconsistent or suspicious?"));

    private AgentRoleParser() {
    }

    /**
     * Format: "role: question; role: question" (a ';' or newline separates roles).
     */
    public static List<AgentRole> parse(@Nullable String spec) {
        if (spec == null || spec.isBlank()) return DEFAULTS;
        List<AgentRole> roles = new ArrayList<>();
        for (String part : spec.split("[;\\n]")) {
            String p = part.strip();
            if (p.isEmpty()) continue;
            int colon = p.indexOf(':');
            if (colon > 0 && colon < p.length() - 1) {
                roles.add(new AgentRole(p.substring(0, colon), p.substring(colon + 1)));
            } else {
                roles.add(new AgentRole(p, "Evaluate the item from the perspective of: " + p));
            }
        }
        return roles.isEmpty() ? DEFAULTS : List.copyOf(roles);
    }
}