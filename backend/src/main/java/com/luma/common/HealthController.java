package com.luma.common;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {
    private final HealthEndpoint health;

    public HealthController(HealthEndpoint health) {
        this.health = health;
    }

    @Operation(summary = "Check application readiness and PostgreSQL connectivity")
    @ApiResponse(responseCode = "200", description = "Ready", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "503", description = "Unavailable", useReturnTypeSchema = true)
    @GetMapping("/api/v1/health")
    public ResponseEntity<Readiness> readiness() {
        var result = health.healthForPath("readiness");
        boolean ready = result != null && Status.UP.equals(result.getStatus());
        return ResponseEntity.status(ready ? 200 : 503)
                .cacheControl(CacheControl.noStore())
                .body(new Readiness(ready ? "UP" : "DOWN"));
    }

    public record Readiness(String status) {}
}
