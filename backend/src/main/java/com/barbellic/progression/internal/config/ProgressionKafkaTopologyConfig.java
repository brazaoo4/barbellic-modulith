package com.barbellic.progression.internal.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class ProgressionKafkaTopologyConfig {

    @Bean
    public NewTopic workoutsSyncedTopic() {
        return TopicBuilder.name("hevy.workouts.synced").partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic workoutsSyncedDltTopic() {
        return TopicBuilder.name("hevy.workouts.synced.dlt").partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic workoutsAnalyzedTopic() {
        return TopicBuilder.name("hevy.workouts.analyzed").partitions(3).replicas(1).build();
    }
}
