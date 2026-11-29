package com.civicshield.legacysim.chaos;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/chaos")
public class ChaosController {

    public record ChaosState(long delayMs, ChaosSettings.FailMode failMode) {
    }

    private final ChaosSettings settings;

    public ChaosController(ChaosSettings settings) {
        this.settings = settings;
    }

    @GetMapping
    public ChaosState get() {
        return new ChaosState(settings.getDelayMs(), settings.getFailMode());
    }

    @PutMapping
    public ResponseEntity<ChaosState> update(@RequestBody ChaosState request) {
        if (request.failMode() == null || request.delayMs() < 0 || request.delayMs() > 60_000) {
            return ResponseEntity.badRequest().build();
        }
        settings.setDelayMs(request.delayMs());
        settings.setFailMode(request.failMode());
        return ResponseEntity.ok(get());
    }
}