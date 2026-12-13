package com.example.gamesaas.controller;

import com.example.gamesaas.service.TelemetryService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/api/telemetry")
public class TelemetryController
{
    private final TelemetryService telemetryService;
    private final byte[] expectedKeyBytes;

    public TelemetryController(TelemetryService telemetryService, @Value("${app.ops.key}") String opsKey,
                               @Value("${app.jwt.secret}") String jwtSecret, Environment env)
    {
        this.telemetryService=telemetryService;
        this.expectedKeyBytes=opsKey.getBytes(StandardCharsets.UTF_8);
        if (env.matchesProfiles("prod") && (opsKey.isBlank() || expectedKeyBytes.length<32 || opsKey.equals(jwtSecret)))
        {
            throw new IllegalArgumentException("APP_OPS_KEY must be an independent secret of at least 32 bytes");
        }
    }

    @GetMapping
    public ResponseEntity<TelemetryService.TelemetrySnapshot> get(@RequestHeader(value = "X-Ops-Key", required = false) String providedKey)
    {
        if (expectedKeyBytes.length==0 || providedKey==null || !MessageDigest.isEqual(expectedKeyBytes, providedKey.getBytes(StandardCharsets.UTF_8)))
        {
            // Return 404 instead of 403 so the ops endpoint's existence isn't leaked.
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(telemetryService.snapshot());
    }
}
