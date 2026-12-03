// Fast non-blocking Actuator HealthIndicator for database reachability so /actuator/health returns 200 UP or 503 DOWN promptly.
package com.arabicquest.config;

import com.arabicquest.service.DatabaseAvailabilityService;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("db")
public class DatabaseHealthIndicator implements HealthIndicator {

    private final DatabaseAvailabilityService availabilityService;

    public DatabaseHealthIndicator(DatabaseAvailabilityService availabilityService) {
        this.availabilityService = availabilityService;
    }

    @Override
    public Health health() {
        boolean up = availabilityService.probeNow(1_500L);
        if (up) {
            return Health.up()
                    .withDetail("latencyMs", availabilityService.getLastLatencyMs())
                    .build();
        }
        return Health.down()
                .withDetail("status", "temporarily_unavailable")
                .build();
    }
}
