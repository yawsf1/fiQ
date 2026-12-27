package ma.fiq.submission.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.io.IOException;
import java.util.UUID;
import ma.fiq.common.Limits;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.security.Actor;
import ma.fiq.common.web.PageResult;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.service.SubmissionService;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
class SubmissionController {
    private final SubmissionService service;

    SubmissionController(SubmissionService service) {
        this.service = service;
    }

    private static String locale() {
        return LocaleContextHolder.getLocale().getLanguage();
    }

    private static String key(String header) {
        if (header == null || !header.matches("[A-Za-z0-9-]{8,64}")) throw new ApiException(ErrorCode.MALFORMED_REQUEST);
        return header;
    }

    @PostMapping("/api/v1/submissions/text")
    @ResponseStatus(HttpStatus.ACCEPTED)
    SubmissionView text(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody TextRequest r) {
        return service.submit(Actor.current().id(), locale(), Kind.TEXT, r.content(), key(key));
    }

    @PostMapping("/api/v1/submissions/url")
    @ResponseStatus(HttpStatus.ACCEPTED)
    SubmissionView url(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody UrlRequest r) {
        return service.submit(Actor.current().id(), locale(), Kind.URL, r.content(), key(key));
    }

    @PostMapping("/api/v1/submissions/phone")
    @ResponseStatus(HttpStatus.ACCEPTED)
    SubmissionView phone(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody PhoneRequest r) {
        return service.submit(Actor.current().id(), locale(), Kind.PHONE, r.content(), key(key));
    }

    @PostMapping("/api/v1/submissions/rib")
    @ResponseStatus(HttpStatus.ACCEPTED)
    SubmissionView rib(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody RibRequest r) {
        return service.submit(Actor.current().id(), locale(), Kind.RIB, r.content(), key(key));
    }

    @PostMapping(value = "/api/v1/submissions/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    SubmissionView media(@RequestHeader("Idempotency-Key") String key, @RequestParam Kind kind, @RequestPart MultipartFile file) throws IOException {
        if (file.isEmpty()) throw new ApiException(ErrorCode.UNSUPPORTED_FILE);
        if (file.getSize() > (kind == Kind.IMAGE ? Limits.IMAGE_BYTES : Limits.AUDIO_BYTES)) throw new ApiException(ErrorCode.PAYLOAD_TOO_LARGE);
        return service.submitMedia(Actor.current().id(), locale(), kind, file.getBytes(), key(key));
    }

    @PostMapping("/api/v1/submissions/{id}/transcript")
    SubmissionView transcript(@PathVariable UUID id, @Valid @RequestBody TextRequest r) {
        return service.complete(Actor.current().id(), id, r.content());
    }

    @GetMapping("/api/v1/submissions")
    PageResult<SubmissionSummary> list(@RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "20") @Min(1) @Max(Limits.PAGE_SIZE_MAX) int size, @RequestParam(required = false) Risk risk) {
        return service.list(Actor.current().id(), page, size, risk == null ? null : risk.name());
    }

    @GetMapping("/api/v1/submissions/usage")
    CheckUsage usage() {
        return service.usage(Actor.current().id());
    }

    @GetMapping("/api/v1/submissions/{id}")
    SubmissionView get(@PathVariable UUID id) {
        return service.get(Actor.current().id(), id);
    }

    @DeleteMapping("/api/v1/submissions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        service.delete(Actor.current().id(), id);
    }

    /** Anonymous check from the landing page. */
    @PostMapping("/api/v1/public/quick-check")
    Analysis quick(@Valid @RequestBody TextRequest r) {
        return service.quick(r.content(), locale());
    }

    @PostMapping("/api/v1/public/questions")
    QuestionAnswer ask(@Valid @RequestBody PublicQuestionRequest r) {
        return service.askAnonymously(r, locale());
    }

    @PostMapping("/api/v1/submissions/{id}/questions")
    QuestionAnswer ask(@PathVariable UUID id, @Valid @RequestBody QuestionRequest r) {
        return service.ask(Actor.current().id(), id, r.question(), locale());
    }
}
