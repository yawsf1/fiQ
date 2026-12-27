package ma.fiq.protection.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.security.Actor;
import ma.fiq.protection.model.Dto.*;
import ma.fiq.protection.service.IncidentService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
class IncidentController {
    private final IncidentService incidents;

    IncidentController(IncidentService incidents) {
        this.incidents = incidents;
    }

    /** Public on purpose: someone who was just scammed should not have to create an account to see what to do. */
    @GetMapping("/api/v1/public/first-aid/{scenario}")
    PlanPreview preview(@PathVariable Scenario scenario) {
        return incidents.preview(scenario);
    }

    @GetMapping("/api/v1/incidents")
    List<IncidentSummary> list() {
        return incidents.list(Actor.current().id());
    }

    @PostMapping("/api/v1/incidents")
    @ResponseStatus(HttpStatus.CREATED)
    IncidentView create(@Valid @RequestBody IncidentRequest r) {
        return incidents.create(Actor.current().id(), r);
    }

    @GetMapping("/api/v1/incidents/{id}")
    IncidentView get(@PathVariable UUID id) {
        return incidents.get(Actor.current().id(), id);
    }

    @PutMapping("/api/v1/incidents/{id}")
    IncidentView update(@PathVariable UUID id, @Valid @RequestBody IncidentUpdate r) {
        return incidents.update(Actor.current().id(), id, r);
    }

    @DeleteMapping("/api/v1/incidents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        incidents.delete(Actor.current().id(), id);
    }

    @PutMapping("/api/v1/incidents/{id}/steps/{code}")
    IncidentView step(@PathVariable UUID id, @PathVariable String code, @RequestBody StepRequest r) {
        return incidents.step(Actor.current().id(), id, code, r.done());
    }

    @PostMapping("/api/v1/incidents/{id}/resolve")
    IncidentView resolve(@PathVariable UUID id) {
        return incidents.status(Actor.current().id(), id, true);
    }

    @PostMapping("/api/v1/incidents/{id}/reopen")
    IncidentView reopen(@PathVariable UUID id) {
        return incidents.status(Actor.current().id(), id, false);
    }

    @PostMapping("/api/v1/incidents/{id}/evidence")
    @ResponseStatus(HttpStatus.CREATED)
    IncidentView evidence(@PathVariable UUID id, @Valid @RequestBody EvidenceRequest r) {
        return incidents.addEvidence(Actor.current().id(), id, r);
    }

    @DeleteMapping("/api/v1/incidents/{id}/evidence/{evidenceId}")
    IncidentView removeEvidence(@PathVariable UUID id, @PathVariable UUID evidenceId) {
        return incidents.removeEvidence(Actor.current().id(), id, evidenceId);
    }

    @GetMapping(value = "/api/v1/incidents/{id}/summary", produces = "text/html;charset=UTF-8")
    ResponseEntity<String> summary(@PathVariable UUID id) {
        Actor a = Actor.current();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"fiq-incident-" + id.toString().substring(0, 8) + ".html\"").body(incidents.summary(a.id(), a.name(), id));
    }
}
