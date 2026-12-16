package org.example.agent.plan;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Optional external capability descriptors. This lets an operator advertise a
 * browser bridge, licensed database API, or another connector without changing
 * the planner. The Java application never stores user website credentials.
 */
@ConfigurationProperties(prefix = "agent")
public record AgentCapabilityProperties(List<ExternalCapability> externalCapabilities) {

    public AgentCapabilityProperties {
        externalCapabilities = externalCapabilities == null ? List.of() : List.copyOf(externalCapabilities);
    }

    public record ExternalCapability(
            String id,
            String name,
            String category,
            String description,
            List<String> toolNames,
            List<String> inputs,
            List<String> outputs,
            String accessMode,
            Boolean sideEffects,
            Boolean available,
            String availabilityNote
    ) {
        public ExternalCapability {
            toolNames = toolNames == null ? List.of() : List.copyOf(toolNames);
            inputs = inputs == null ? List.of() : List.copyOf(inputs);
            outputs = outputs == null ? List.of() : List.copyOf(outputs);
        }
    }
}
