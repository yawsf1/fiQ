package ma.fiq.intelligence.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import ma.fiq.common.Limits;
import ma.fiq.common.security.Actor;
import ma.fiq.common.text.Indicators;
import ma.fiq.intelligence.model.Dto.*;
import ma.fiq.intelligence.service.ModerationService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
class IndicatorController {
    private final ModerationService moderation;

    IndicatorController(ModerationService moderation) {
        this.moderation = moderation;
    }

    @GetMapping("/api/v1/indicators/lookup")
    IndicatorLookup lookup(@RequestParam Indicators.Type type, @RequestParam @Size(max = Limits.INDICATOR_MAX) String value) {
        return moderation.lookup(Actor.current(), type, value);
    }

    @PostMapping("/api/v1/indicators/reports")
    @ResponseStatus(HttpStatus.CREATED)
    IndicatorLookup report(@Valid @RequestBody IndicatorReportRequest r) {
        return moderation.report(Actor.current(), r);
    }

    @PostMapping("/api/v1/indicators/{id}/stance")
    IndicatorResult stance(@PathVariable UUID id, @Valid @RequestBody StanceRequest r) {
        return moderation.stance(Actor.current(), id, r);
    }
}
