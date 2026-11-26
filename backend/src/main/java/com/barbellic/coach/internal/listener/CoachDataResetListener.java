package com.barbellic.coach.internal.listener;

import com.barbellic.coach.internal.repository.AiCoachingReportRepository;
import com.barbellic.coach.internal.repository.AthleteContextRepository;
import com.barbellic.shared.event.UserTrainingDataClearedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class CoachDataResetListener {

    private final AiCoachingReportRepository reportRepository;
    private final AthleteContextRepository contextRepository;

    public CoachDataResetListener(
        AiCoachingReportRepository reportRepository,
        AthleteContextRepository contextRepository
    ) {
        this.reportRepository = reportRepository;
        this.contextRepository = contextRepository;
    }

    @EventListener
    public void onUserTrainingDataCleared(UserTrainingDataClearedEvent event) {
        reportRepository.deleteByUserId(event.userId());
        if (event.includePersonalLogs()) {
            contextRepository.deleteByUserId(event.userId());
        }
    }
}
