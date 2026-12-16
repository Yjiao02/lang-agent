package org.example.agent.plan;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Runtime catalog used for goal decomposition and tool selection.
 */
@Component
public class CapabilityRegistry {

    private final List<CapabilityProvider> providers;

    public CapabilityRegistry(List<CapabilityProvider> providers) {
        this.providers = providers == null ? List.of() : List.copyOf(providers);
    }

    public List<Capability> all() {
        Map<String, Capability> byId = new LinkedHashMap<>();
        for (CapabilityProvider provider : providers) {
            if (provider == null || provider.capabilities() == null) {
                continue;
            }
            for (Capability capability : provider.capabilities()) {
                if (capability == null || capability.id() == null || capability.id().isBlank()) {
                    continue;
                }
                byId.putIfAbsent(capability.id(), capability);
            }
        }
        return byId.values().stream()
                .sorted(java.util.Comparator.comparing(Capability::id))
                .toList();
    }

    public Optional<Capability> find(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return all().stream().filter(c -> c.id().equals(id.trim())).findFirst();
    }

    /**
     * Stable text representation supplied to the planning model. Only IDs that
     * appear here may be selected as planned capabilities.
     */
    public String catalogText() {
        List<Capability> capabilities = all();
        if (capabilities.isEmpty()) {
            return "(no capabilities registered)";
        }
        StringBuilder out = new StringBuilder();
        for (Capability capability : capabilities) {
            out.append("- capabilityId: ").append(capability.id()).append("\n")
                    .append("  name: ").append(oneLine(capability.name())).append("\n")
                    .append("  category: ").append(oneLine(capability.category())).append("\n")
                    .append("  description: ").append(oneLine(capability.description())).append("\n")
                    .append("  tools: ").append(join(capability.toolNames())).append("\n")
                    .append("  inputs: ").append(join(capability.inputs())).append("\n")
                    .append("  outputs: ").append(join(capability.outputs())).append("\n")
                    .append("  accessMode: ").append(oneLine(capability.accessMode())).append("\n")
                    .append("  sideEffects: ").append(capability.sideEffects()).append("\n")
                    .append("  available: ").append(capability.available()).append("\n");
            if (capability.availabilityNote() != null
                    && !capability.availabilityNote().isBlank()) {
                out.append("  availabilityNote: ")
                        .append(oneLine(capability.availabilityNote())).append("\n");
            }
            out.append("\n");
        }
        return out.toString().trim();
    }

    private static String join(List<String> values) {
        return values == null || values.isEmpty() ? "(none)" : String.join(", ", values);
    }

    private static String oneLine(String value) {
        return value == null ? "" : value.replaceAll("\\s+", " ").trim();
    }
}
