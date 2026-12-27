package ma.fiq.submission.controller;

import java.util.UUID;
import ma.fiq.common.error.ApiException;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.service.AiHealthService;
import ma.fiq.submission.service.SubmissionService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
class AdminSubmissionController {
    private final SubmissionService service;
    private final AiHealthService ai;

    AdminSubmissionController(SubmissionService service, AiHealthService ai) {
        this.service = service;
        this.ai = ai;
    }

    @GetMapping("/api/v1/admin/submissions/{id}")
    AdminSubmission review(@PathVariable UUID id) {
        return service.review(id).orElseThrow(ApiException::notFound);
    }

    @GetMapping("/api/v1/admin/ai")
    @PreAuthorize("hasRole('ADMIN')")
    AiHealth health() {
        return ai.health();
    }
}
