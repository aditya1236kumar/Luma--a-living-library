package com.luma.analytics;

import com.luma.auth.AccountService.Profile;
import com.luma.common.ReaderTime;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me/analytics")
class AnalyticsController {
    private final AnalyticsService analytics;

    AnalyticsController(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    @GetMapping
    AnalyticsService.Dashboard dashboard(@AuthenticationPrincipal Profile reader,
                                         @RequestParam(defaultValue="UTC") String zone) {
        return analytics.dashboard(reader.id(), ReaderTime.zone(zone), Instant.now());
    }

    record Targets(@NotNull Integer year, @Positive @Max(1440) Integer dailyMinutes,
                   @Positive Integer monthlyPages, @Positive Integer annualBooks) {}

    @PutMapping("/goals")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void goals(@AuthenticationPrincipal Profile reader, @RequestParam(defaultValue="UTC") String zone,
               @Valid @RequestBody Targets targets) {
        analytics.save(reader.id(), ReaderTime.zone(zone), Instant.now(), targets);
    }
}
