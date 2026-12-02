package com.agentgate.orchestrator.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class KafkaConfig {

    public static final String ACTION_EVENTS_TOPIC = "action-events";
    public static final String ACTION_EVENTS_DLT_TOPIC = "action-events.DLT";

    @Bean
    public NewTopic actionEventsTopic() {
        return TopicBuilder.name(ACTION_EVENTS_TOPIC)
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic actionEventsDltTopic() {
        return TopicBuilder.name(ACTION_EVENTS_DLT_TOPIC)
                .partitions(3)
                .replicas(1)
                .build();
    }
}