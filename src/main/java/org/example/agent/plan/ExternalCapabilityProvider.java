package org.example.agent.plan;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ExternalCapabilityProvider implements CapabilityProvider {

    private final AgentCapabilityProperties properties;

    public ExternalCapabilityProvider(AgentCapabilityProperties properties) {
        this.properties = properties;
    }

    @Override
    public List<Capability> capabilities() {
        return properties.externalCapabilities().stream()
                .filter(item -> item != null && item.id() != null && !item.id().isBlank())
                .map(item -> new Capability(
                        item.id().trim(),
                        value(item.name(), item.id()),
                        value(item.category(), "EXTERNAL"),
                        value(item.description(), ""),
                        item.toolNames(),
                        item.inputs(),
                        item.outputs(),
                        value(item.accessMode(), "EXTERNAL"),
                        Boolean.TRUE.equals(item.sideEffects()),
                        Boolean.TRUE.equals(item.available()),
                        value(item.availabilityNote(), "")))
                .toList();
    }

    private static String value(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
