package com.barbellic.coach.internal.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class CoachKafkaTopologyConfig {

    @Bean
    public NewTopic workoutsAnalyzedDltTopic() {
        return TopicBuilder.name("hevy.workouts.analyzed.dlt").partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic coachReportReadyTopic() {
        return TopicBuilder.name("hevy.coach.report.ready").partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic athleteReplyReceivedTopic() {
        return TopicBuilder.name("hevy.athlete.reply.received").partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic athleteReplyReceivedDltTopic() {
        return TopicBuilder.name("hevy.athlete.reply.received.dlt").partitions(3).replicas(1).build();
    }
}
