package org.example.agent.plan;

import java.util.List;

/**
 * Extension point for plugging a new source or tool pack into the agent.
 * Providers can represent local graph tools, public APIs, licensed APIs, or
 * user-authenticated browser bridges without changing the planner.
 */
public interface CapabilityProvider {

    List<Capability> capabilities();
}
