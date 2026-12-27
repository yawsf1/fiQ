package ma.fiq.submission.service;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Hashes;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.text.TextNormalizer;
import ma.fiq.common.web.PageResult;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.repository.CheckUsageRepository;
import ma.fiq.submission.repository.PendingMediaRepository;
import ma.fiq.submission.repository.SubmissionRepository;
import ma.fiq.submission.service.analysis.Analyzer;
import ma.fiq.submission.service.analysis.MediaReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SubmissionService {
    private static final Logger log = LoggerFactory.getLogger(SubmissionService.class);
    private final CheckUsageRepository usages;
    private final SubmissionRepository submissions;
    private final PendingMediaRepository pendingMedia;
    private final TransactionTemplate tx;
    private final Outbox outbox;
    private final JsonCache cache;
    private final Analyzer analyzer;
    private final MediaReader media;
    private final ServiceClient accounts;
    private final MeterRegistry metrics;
    private final String pepper;
    private final QuestionService questions;
    private final Answers answers;

    public SubmissionService(CheckUsageRepository usages, SubmissionRepository submissions, PendingMediaRepository pendingMedia, TransactionTemplate tx, Outbox outbox, JsonCache cache, Analyzer analyzer, MediaReader media, ServiceClient accountClient,
                      MeterRegistry metrics, @Value("${fiq.pepper}") String pepper, QuestionService questions, Answers answers) {
        this.usages = usages;
        this.submissions = submissions;
        this.pendingMedia = pendingMedia;
        this.tx = tx;
        this.outbox = outbox;
        this.cache = cache;
        this.analyzer = analyzer;
        this.media = media;
        this.accounts = accountClient;
        this.metrics = metrics;
        this.pepper = pepper;
        this.questions = questions;
        this.answers = answers;
    }

    public record Entitlements(String plan, int dailyChecks) {}
    public record Contribution(String region, boolean contribute) {}

    private static String hash(Kind kind, String content) {
        return Hashes.sha256((kind == Kind.IMAGE || kind == Kind.VOICE ? Kind.TEXT : kind) + "|" + TextNormalizer.normalize(content));
    }

    private Entitlements entitlements(UUID userId) {
        return cache.get("entitlements:" + userId, Duration.ofSeconds(30), Entitlements.class,
            () -> accounts.callOr(new Entitlements("FREE", 20), c -> c.get().uri("/internal/users/{id}/entitlements", userId).retrieve().body(Entitlements.class)));
    }

    private CheckUsageRepository.Used used(UUID userId) {
        return usages.last24Hours(userId);
    }

    /** What the counter in the navigation bar shows. {@code nextAt} is when the oldest check leaves the 24-hour window. */
    public CheckUsage usage(UUID userId) {
        Entitlements e = entitlements(userId);
        CheckUsageRepository.Used u = used(userId);
        return new CheckUsage(e.plan, u.n(), e.dailyChecks, u.oldest() == null ? null : u.oldest().plus(Duration.ofHours(24)));
    }

    public void dropEntitlements(UUID userId) {
        cache.evict("entitlements:" + userId);
    }

    public SubmissionView submit(UUID userId, String locale, Kind kind, String content, String key) {
        if (kind == Kind.URL || kind == Kind.PHONE || kind == Kind.RIB) {
            if (Indicators.normalize(Indicators.Type.valueOf(kind.name()), content, pepper).isEmpty()) {
                throw ApiException.field("content", "INVALID_" + kind, "validation.invalid" + kind.name().charAt(0) + kind.name().substring(1).toLowerCase(), Map.of());
            }
        }
        return store(userId, locale, kind, content.strip(), key, null, null);
    }

    public SubmissionView submitMedia(UUID userId, String locale, Kind kind, byte[] bytes, String key) {
        String mime;
        if (kind == Kind.IMAGE) {
            MediaReader.validateImage(bytes);
            mime = "image/" + MediaReader.imageType(bytes);
        } else if (kind == Kind.VOICE) {
            mime = "audio/" + MediaReader.audioType(bytes);
        } else {
            throw new ApiException(ErrorCode.MALFORMED_REQUEST);
        }
        return store(userId, locale, kind, null, key, bytes, mime);
    }

    private SubmissionView store(UUID userId, String locale, Kind kind, String content, String key, byte[] bytes, String mime) {
        Optional<SubmissionView> replay = submissions.byKey(userId, key);
        if (replay.isPresent()) return replay.get();
        int limit = entitlements(userId).dailyChecks;
        UUID id = UUID.randomUUID();
        tx.executeWithoutResult(s -> {
            // One at a time per person, so parallel requests cannot slip past the limit together.
            submissions.lockPerson(userId);
            int n = submissions.create(id, userId, key, kind, content, content == null ? null : hash(kind, content), locale);
            if (n == 0) return; // a concurrent request with the same key won
            CheckUsageRepository.Used used = used(userId);
            if (used.n() >= limit) {
                long wait = used.oldest() == null ? 0 : Math.max(1, Duration.between(Instant.now(), used.oldest().plus(Duration.ofHours(24))).toSeconds());
                throw new ApiException(ErrorCode.QUOTA_EXCEEDED, Map.of("limit", limit, "retryAfter", wait));
            }
            usages.add(id, userId);
            if (bytes != null) pendingMedia.save(id, mime, bytes);
            outbox.publish(Events.SUBMISSION_RECEIVED, new Events.SubmissionReceived(id));
        });
        metrics.counter("fiq.submissions", "kind", kind.name()).increment();
        return submissions.byKey(userId, key).orElseThrow();
    }

    /** Text typed by the user when a screenshot or voice note could not be read. */
    public SubmissionView complete(UUID userId, UUID id, String text) {
        tx.executeWithoutResult(s -> {
            int n = submissions.complete(id, userId, text.strip(), hash(Kind.TEXT, text));
            if (n == 0) throw ApiException.notFound();
            outbox.publish(Events.SUBMISSION_RECEIVED, new Events.SubmissionReceived(id));
        });
        return get(userId, id);
    }

    /** Runs outside a transaction because it waits on OCR and the model; the final write is a guarded transition. */
    public void process(UUID id) {
        SubmissionRepository.Work w = submissions.start(id).orElse(null);
        if (w == null) return;
        String text = w.content();
        if (text == null) {
            byte[] bytes = pendingMedia.find(id).orElse(null);
            Optional<String> read = bytes == null ? Optional.empty() : w.kind() == Kind.IMAGE ? media.readImage(bytes) : media.transcribe(bytes);
            pendingMedia.delete(id);
            if (read.isEmpty()) {
                submissions.needsInput(id);
                return;
            }
            text = read.get().length() > ma.fiq.common.Limits.MESSAGE_MAX ? read.get().substring(0, ma.fiq.common.Limits.MESSAGE_MAX) : read.get();
            submissions.setContent(id, text, hash(w.kind(), text));
        }
        Analysis a = analyzer.analyze(w.kind(), text, w.locale(), true);
        answers.count(Answers.CHECK);
        Contribution c = accounts.callOr(new Contribution(null, false), x -> x.get().uri("/internal/users/{id}/contribution", w.userId()).retrieve().body(Contribution.class));
        String body = text;
        tx.executeWithoutResult(s -> {
            boolean duplicate = submissions.sentBefore(id, w.userId(), hash(w.kind(), body), w.createdAt());
            int n = submissions.finish(id, a, duplicate);
            if (n == 0) return;
            var refs = analyzer.indicators(body).stream().map(i -> new Events.IndicatorRef(i.type().name(), i.value(), i.display())).toList();
            outbox.publish(Events.SUBMISSION_ANALYZED, new Events.SubmissionAnalyzed(id, w.userId(), w.kind().name(), hash(w.kind(), body), Indicators.redact(body), a.language(), a.category(), a.risk().name(),
                a.score(), c.region(), refs, c.contribute(), Instant.now(), w.createdAt(), a.scam()));
        });
        metrics.timer("fiq.submission.processing", "kind", w.kind().name(), "mode", a.mode()).record(Duration.between(w.createdAt(), Instant.now()).toMillis(), TimeUnit.MILLISECONDS);
    }

    @Scheduled(fixedDelay = 60_000)
    public void failStuck() {
        int n = submissions.failStuck();
        if (n > 0) log.warn("Marked {} stuck submissions as failed", n);
        pendingMedia.deleteRead();
    }

    @Scheduled(fixedDelay = 3_600_000)
    public void forgetOldUsage() {
        usages.forgetOld();
    }

    public SubmissionView get(UUID userId, UUID id) {
        return submissions.find(id, userId).orElseThrow(ApiException::notFound);
    }

    public QuestionAnswer ask(UUID userId, UUID id, String question, String locale) {
        SubmissionView s = get(userId, id);
        if (s.analysis() == null || s.content() == null) throw new ApiException(ErrorCode.INVALID_STATE);
        return questions.answer(s.content(), s.analysis(), question, locale, Hashes.hmac(userId.toString(), pepper));
    }

    public PageResult<SubmissionSummary> list(UUID userId, int page, int size, String risk) {
        long total = submissions.count(userId, risk);
        var items = submissions.page(userId, risk, page, size);
        return new PageResult<>(items, total, page, size);
    }

    public void delete(UUID userId, UUID id) {
        if (submissions.delete(id, userId) == 0) throw ApiException.notFound();
    }

    public Optional<AdminSubmission> review(UUID id) {
        return submissions.any(id)
            .map(v -> new AdminSubmission(v.id(), v.kind(), v.content() == null ? null : Indicators.redact(v.content()), v.status(), v.analysis(), v.createdAt(), v.demo()));
    }

    public Optional<Shared> shared(UUID id) {
        return submissions.shared(id);
    }

    /** Anonymous check: the same reading as a full one, but links are not opened and nothing is stored. */
    public Analysis quick(String content, String locale) {
        answers.count(Answers.CHECK);
        return analyzer.analyze(Kind.TEXT, content, locale, false);
    }

    /** The message is read again instead of trusting a result sent by the browser; the cache makes that free. */
    public QuestionAnswer askAnonymously(PublicQuestionRequest r, String locale) {
        return questions.answer(r.content(), analyzer.analyze(Kind.TEXT, r.content(), locale, false), r.question(), locale, null);
    }

    public void onLinked(Events.ReportLinked e) {
        submissions.link(e);
    }

    public void onCampaignChanged(Events.CampaignChanged e) {
        if (e.status().equals("REJECTED")) submissions.unlink(e.campaignId());
        else submissions.campaignChanged(e);
        if (e.status().equals("VERIFIED")) {
            List<UUID> owners = submissions.ownersIn(e.campaignId());
            outbox.publish(Events.REPORTERS_ALERTED, new Events.CampaignVerified(e.campaignId(), e.name(), owners));
        }
    }
}
