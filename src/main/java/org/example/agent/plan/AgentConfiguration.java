package org.example.agent.plan;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AgentCapabilityProperties.class)
public class AgentConfiguration {
}
