package com.barbellic.notification.internal.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class NotificationKafkaTopologyConfig {

    @Bean
    public NewTopic coachReportReadyDltTopic() {
        return TopicBuilder.name("hevy.coach.report.ready.dlt").partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic systemAlertTopic() {
        return TopicBuilder.name("hevy.system.alert").partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic systemAlertDltTopic() {
        return TopicBuilder.name("hevy.system.alert.dlt").partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic anomalyFeedbackTopic() {
        return TopicBuilder.name("hevy.anomaly.feedback").partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic anomalyFeedbackDltTopic() {
        return TopicBuilder.name("hevy.anomaly.feedback.dlt").partitions(3).replicas(1).build();
    }
}
