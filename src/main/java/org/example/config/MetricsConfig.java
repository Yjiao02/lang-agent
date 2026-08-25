package org.example.config;

import dev.langchain4j.micrometer.metrics.listeners.MicrometerMetricsChatModelListener;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MetricsConfig {

    @Bean
    public MicrometerMetricsChatModelListener listener(MeterRegistry meterRegistry) {
        return new MicrometerMetricsChatModelListener(meterRegistry);
    }
}

/*
View the token usage metric at:
http://localhost:8080/actuator/metrics/gen_ai.client.token.usage
Input tokens: /actuator/metrics/gen_ai.client.token.usage?tag=gen_ai.token.type:input
Output tokens: /actuator/metrics/gen_ai.client.token.usage?tag=gen_ai.token.type:output
*/