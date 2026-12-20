package ma.fiq.submission.ingest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.Limits;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.security.Actor;
import ma.fiq.common.web.PageResult;
import ma.fiq.submission.Dto.*;
import ma.fiq.submission.ai.AiRouter;
import ma.fiq.submission.analysis.Analyzer;
import ma.fiq.submission.analysis.MediaReader;
import ma.fiq.submission.questions.Answers;
import ma.fiq.submission.questions.QuestionService;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
class SubmissionController {
    private final SubmissionService service;
    private final Analyzer analyzer;
    private final AiRouter ai;
    private final MediaReader media;
    private final JdbcClient jdbc;
    private final QuestionService questions;
    private final Answers answers;

    SubmissionController(SubmissionService service, Analyzer analyzer, AiRouter ai, MediaReader media, JdbcClient jdbc, QuestionService questions, Answers answers) {
        this.service = service;
        this.analyzer = analyzer;
        this.ai = ai;
        this.media = media;
        this.jdbc = jdbc;
        this.questions = questions;
        this.answers = answers;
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

    /** Anonymous check from the landing page: the same reading as a full check, but links are not opened and nothing is stored. */
    @PostMapping("/api/v1/public/quick-check")
    Analysis quick(@Valid @RequestBody TextRequest r) {
        answers.count(Answers.CHECK);
        return analyzer.analyze(Kind.TEXT, r.content(), locale(), false);
    }

    /** The message is read again instead of trusting a result sent by the browser; the cache makes that free. */
    @PostMapping("/api/v1/public/questions")
    QuestionAnswer ask(@Valid @RequestBody PublicQuestionRequest r) {
        return questions.answer(r.content(), analyzer.analyze(Kind.TEXT, r.content(), locale(), false), r.question(), locale(), null);
    }

    @PostMapping("/api/v1/submissions/{id}/questions")
    QuestionAnswer ask(@PathVariable UUID id, @Valid @RequestBody QuestionRequest r) {
        return service.ask(Actor.current().id(), id, r.question(), locale());
    }

    @GetMapping("/api/v1/admin/submissions/{id}")
    AdminSubmission review(@PathVariable UUID id) {
        return service.review(id).orElseThrow(ApiException::notFound);
    }

    @GetMapping("/api/v1/admin/ai")
    @PreAuthorize("hasRole('ADMIN')")
    AiHealth health() {
        record Stat(String provider, long calls, long failures, long latency, long in, long out) {}
        List<Stat> stats = jdbc.sql("select provider, count(*), count(*) filter (where outcome <> 'OK'), coalesce(avg(latency_ms), 0)::bigint, coalesce(sum(input_tokens), 0), coalesce(sum(output_tokens), 0) from ai_call where at > now() - interval '24 hours' group by provider")
            .query((r, n) -> new Stat(r.getString(1), r.getLong(2), r.getLong(3), r.getLong(4), r.getLong(5), r.getLong(6))).list();
        var providers = ai.providers().stream().map(p -> {
            Stat s = stats.stream().filter(x -> x.provider.equals(p.name())).findFirst().orElse(new Stat(p.name(), 0, 0, 0, 0, 0));
            return new AiProviderHealth(p.name(), p.model(), true, ai.circuit(p), s.calls, s.failures, s.latency, s.in, s.out);
        }).toList();
        boolean available = providers.stream().anyMatch(p -> p.circuit().equals("CLOSED") || p.circuit().equals("HALF_OPEN"));
        return new AiHealth(available, available ? "RULES_AI" : "RULES", providers, media.ocrAvailable(), media.speechAvailable(), answers.lastWeek());
    }

    @GetMapping("/internal/submissions/{id}")
    SubmissionService.Shared shared(@PathVariable UUID id) {
        return service.shared(id).orElseThrow(ApiException::notFound);
    }
}
