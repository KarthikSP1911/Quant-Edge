package com.quantedge.backend.ml;

import com.quantedge.backend.repository.RiskForecastRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the ML risk job after each US market close (22:30 UTC on weekdays by default, overridable
 * with {@code ML_RISK_CRON}). On startup, if no forecast exists yet, it starts one run in the
 * background so a freshly enabled install has data without waiting for the evening.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "ml.enabled", havingValue = "true")
public class RiskForecastScheduler {

    private final RiskForecastJob job;
    private final RiskForecastRepository riskForecastRepository;
    private final boolean bootstrapWhenEmpty;

    public RiskForecastScheduler(
            RiskForecastJob job,
            RiskForecastRepository riskForecastRepository,
            @Value("${ml.risk.bootstrap-when-empty:true}") boolean bootstrapWhenEmpty) {
        this.job = job;
        this.riskForecastRepository = riskForecastRepository;
        this.bootstrapWhenEmpty = bootstrapWhenEmpty;
    }

    @Scheduled(cron = "${ml.risk.cron:0 30 22 * * MON-FRI}", zone = "UTC")
    public void runDaily() {
        try {
            job.run();
        } catch (RuntimeException ex) {
            log.error("Scheduled ML risk run failed", ex);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void bootstrap() {
        if (bootstrapWhenEmpty && riskForecastRepository.count() == 0) {
            log.info("No risk forecasts yet - starting a first ML risk run in the background");
            job.runAsync();
        }
    }
}
