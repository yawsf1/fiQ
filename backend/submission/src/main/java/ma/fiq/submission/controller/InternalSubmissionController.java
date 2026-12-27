package ma.fiq.submission.controller;

import java.util.UUID;
import ma.fiq.common.error.ApiException;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.service.SubmissionService;
import org.springframework.web.bind.annotation.*;

@RestController
class InternalSubmissionController {
    private final SubmissionService service;

    InternalSubmissionController(SubmissionService service) {
        this.service = service;
    }

    @GetMapping("/internal/submissions/{id}")
    Shared shared(@PathVariable UUID id) {
        return service.shared(id).orElseThrow(ApiException::notFound);
    }
}
