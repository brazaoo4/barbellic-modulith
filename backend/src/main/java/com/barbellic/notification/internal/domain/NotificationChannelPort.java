package com.barbellic.notification.internal.domain;

public interface NotificationChannelPort {
    ChannelType supports();
    void sendWorkoutAnalysis(String destination, FormattedCoachMessage message);
    void sendSystemAlert(String destination, String alertCode, String alertText);
}
