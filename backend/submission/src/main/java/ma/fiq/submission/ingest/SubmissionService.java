package ma.fiq.submission.ingest;

import io.micrometer.core.instrument.MeterRegistry;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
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
import ma.fiq.submission.Dto.*;
import ma.fiq.submission.analysis.Analyzer;
import ma.fiq.submission.analysis.MediaReader;
import ma.fiq.submission.questions.Answers;
import ma.fiq.submission.questions.QuestionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Service
public class SubmissionService {
    private static final Logger log = LoggerFactory.getLogger(SubmissionService.class);
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Outbox outbox;
    private final JsonMapper json;
    private final JsonCache cache;
    private final Analyzer analyzer;
    private final MediaReader media;
    private final ServiceClient accounts;
    private final MeterRegistry metrics;
    private final String pepper;
    private final QuestionService questions;
    private final Answers answers;

    SubmissionService(JdbcClient jdbc, TransactionTemplate tx, Outbox outbox, JsonMapper json, JsonCache cache, Analyzer analyzer, MediaReader media, ServiceClient accountClient,
                      MeterRegistry metrics, @Value("${fiq.pepper}") String pepper, QuestionService questions, Answers answers) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.outbox = outbox;
        this.json = json;
        this.cache = cache;
        this.analyzer = analyzer;
        this.media = media;
        this.accounts = accountClient;
        this.metrics = metrics;
        this.pepper = pepper;
        this.questions = questions;
        this.answers = answers;
    }

    record Entitlements(String plan, int dailyChecks) {}
    record Contribution(String region, boolean contribute) {}

    private SubmissionView view(ResultSet r, int n) throws SQLException {
        String result = r.getString("result");
        Timestamp done = r.getTimestamp("completed_at");
        Analysis a = result == null ? null : json.readValue(result, Analysis.class);
        UUID campaign = r.getObject("campaign_id", UUID.class);
        if (a != null && campaign != null && a.campaign() == null) {
            // Linked after analysis, once enough other people reported the same thing.
            a = new Analysis(a.risk(), a.score(), a.category(), a.language(), a.signals(), a.indicators(), new CampaignMatch(campaign, r.getString("campaign_name"), r.getString("campaign_status"), 0, 0, 0, false),
                a.modelConfidence(), a.indicatorReputation(), a.campaignVerified(), a.mode(), a.explanation(), a.actions(), a.model(), a.promptVersion(), a.scam());
        }
        return new SubmissionView(r.getObject("id", UUID.class), Kind.valueOf(r.getString("kind")), r.getString("content"), Status.valueOf(r.getString("status")), r.getBoolean("duplicate"), a,
            r.getTimestamp("created_at").toInstant(), done == null ? null : done.toInstant(), r.getBoolean("demo"));
    }

    private static String hash(Kind kind, String content) {
        return Hashes.sha256((kind == Kind.IMAGE || kind == Kind.VOICE ? Kind.TEXT : kind) + "|" + TextNormalizer.normalize(content));
    }

    private Entitlements entitlements(UUID userId) {
        return cache.get("entitlements:" + userId, Duration.ofSeconds(30), Entitlements.class,
            () -> accounts.callOr(new Entitlements("FREE", 20), c -> c.get().uri("/internal/users/{id}/entitlements", userId).retrieve().body(Entitlements.class)));
    }

    private record Used(int n, Instant oldest) {}

    private Used used(UUID userId) {
        return jdbc.sql("select count(*), min(at) from check_usage where user_id = ? and at > now() - interval '24 hours'").param(userId)
            .query((r, n) -> new Used(r.getInt(1), r.getTimestamp(2) == null ? null : r.getTimestamp(2).toInstant())).single();
    }

    /** What the counter in the navigation bar shows. {@code nextAt} is when the oldest check leaves the 24-hour window. */
    public CheckUsage usage(UUID userId) {
        Entitlements e = entitlements(userId);
        Used u = used(userId);
        return new CheckUsage(e.plan, u.n, e.dailyChecks, u.oldest == null ? null : u.oldest.plus(Duration.ofHours(24)));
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
        Optional<SubmissionView> replay = jdbc.sql("select * from submission where user_id = ? and idempotency_key = ?").params(userId, key).query(this::view).optional();
        if (replay.isPresent()) return replay.get();
        int limit = entitlements(userId).dailyChecks;
        UUID id = UUID.randomUUID();
        tx.executeWithoutResult(s -> {
            // One at a time per person, so parallel requests cannot slip past the limit together.
            jdbc.sql("select pg_advisory_xact_lock(hashtextextended(?, 0))").param(userId.toString()).query((r, i) -> 0).single();
            int n = jdbc.sql("insert into submission(id, user_id, idempotency_key, kind, content, content_hash, locale, status) values (?, ?, ?, ?, ?, ?, ?, 'RECEIVED') on conflict (user_id, idempotency_key) do nothing")
                .params(id, userId, key, kind.name(), content, content == null ? null : hash(kind, content), locale).update();
            if (n == 0) return; // a concurrent request with the same key won
            Used used = used(userId);
            if (used.n >= limit) {
                long wait = used.oldest == null ? 0 : Math.max(1, Duration.between(Instant.now(), used.oldest.plus(Duration.ofHours(24))).toSeconds());
                throw new ApiException(ErrorCode.QUOTA_EXCEEDED, Map.of("limit", limit, "retryAfter", wait));
            }
            jdbc.sql("insert into check_usage(submission_id, user_id) values (?, ?)").params(id, userId).update();
            if (bytes != null) jdbc.sql("insert into pending_media(submission_id, mime, bytes) values (?, ?, ?)").params(id, mime, bytes).update();
            outbox.publish(Events.SUBMISSION_RECEIVED, new Events.SubmissionReceived(id));
        });
        metrics.counter("fiq.submissions", "kind", kind.name()).increment();
        return jdbc.sql("select * from submission where user_id = ? and idempotency_key = ?").params(userId, key).query(this::view).single();
    }

    /** Text typed by the user when a screenshot or voice note could not be read. */
    public SubmissionView complete(UUID userId, UUID id, String text) {
        tx.executeWithoutResult(s -> {
            int n = jdbc.sql("update submission set content = ?, content_hash = ?, status = 'RECEIVED' where id = ? and user_id = ? and status = 'NEEDS_INPUT'").params(text.strip(), hash(Kind.TEXT, text), id, userId).update();
            if (n == 0) throw ApiException.notFound();
            outbox.publish(Events.SUBMISSION_RECEIVED, new Events.SubmissionReceived(id));
        });
        return get(userId, id);
    }

    private record Work(UUID userId, Kind kind, String content, String locale, Instant createdAt) {}

    /** Runs outside a transaction because it waits on OCR and the model; the final write is a guarded transition. */
    public void process(UUID id) {
        Work w = jdbc.sql("update submission set status = 'ANALYZING' where id = ? and status in ('RECEIVED', 'ANALYZING') returning user_id, kind, content, locale, created_at").param(id)
            .query((r, n) -> new Work(r.getObject(1, UUID.class), Kind.valueOf(r.getString(2)), r.getString(3), r.getString(4), r.getTimestamp(5).toInstant())).optional().orElse(null);
        if (w == null) return;
        String text = w.content;
        if (text == null) {
            byte[] bytes = jdbc.sql("select bytes from pending_media where submission_id = ?").param(id).query((r, n) -> r.getBytes(1)).optional().orElse(null);
            Optional<String> read = bytes == null ? Optional.empty() : w.kind == Kind.IMAGE ? media.readImage(bytes) : media.transcribe(bytes);
            jdbc.sql("delete from pending_media where submission_id = ?").param(id).update();
            if (read.isEmpty()) {
                jdbc.sql("update submission set status = 'NEEDS_INPUT' where id = ?").param(id).update();
                return;
            }
            text = read.get().length() > ma.fiq.common.Limits.MESSAGE_MAX ? read.get().substring(0, ma.fiq.common.Limits.MESSAGE_MAX) : read.get();
            jdbc.sql("update submission set content = ?, content_hash = ? where id = ?").params(text, hash(w.kind, text), id).update();
        }
        Analysis a = analyzer.analyze(w.kind, text, w.locale, true);
        answers.count(Answers.CHECK);
        Contribution c = accounts.callOr(new Contribution(null, false), x -> x.get().uri("/internal/users/{id}/contribution", w.userId).retrieve().body(Contribution.class));
        String body = text;
        tx.executeWithoutResult(s -> {
            boolean duplicate = jdbc.sql("select exists(select 1 from submission where user_id = ? and content_hash = ? and id <> ? and created_at < ? and status = 'COMPLETED')")
                .params(w.userId, hash(w.kind, body), id, Timestamp.from(w.createdAt)).query(Boolean.class).single();
            int n = jdbc.sql("update submission set status = 'COMPLETED', risk = ?, score = ?, category = ?, language = ?, result = ?::jsonb, duplicate = ?, campaign_id = ?, campaign_name = ?, campaign_status = ?, completed_at = now() where id = ? and status = 'ANALYZING'")
                .params(a.risk().name(), a.score(), a.category(), a.language(), json.writeValueAsString(a), duplicate, a.campaign() == null ? null : a.campaign().id(),
                    a.campaign() == null ? null : a.campaign().name(), a.campaign() == null ? null : a.campaign().status(), id).update();
            if (n == 0) return;
            var refs = analyzer.indicators(body).stream().map(i -> new Events.IndicatorRef(i.type().name(), i.value(), i.display())).toList();
            outbox.publish(Events.SUBMISSION_ANALYZED, new Events.SubmissionAnalyzed(id, w.userId, w.kind.name(), hash(w.kind, body), Indicators.redact(body), a.language(), a.category(), a.risk().name(),
                a.score(), c.region(), refs, c.contribute(), Instant.now(), w.createdAt, a.scam()));
        });
        metrics.timer("fiq.submission.processing", "kind", w.kind.name(), "mode", a.mode()).record(Duration.between(w.createdAt, Instant.now()).toMillis(), TimeUnit.MILLISECONDS);
    }

    @Scheduled(fixedDelay = 60_000)
    public void failStuck() {
        int n = jdbc.sql("update submission set status = 'FAILED' where status in ('RECEIVED', 'ANALYZING') and created_at < now() - interval '5 minutes'").update();
        if (n > 0) log.warn("Marked {} stuck submissions as failed", n);
        jdbc.sql("delete from pending_media m using submission s where s.id = m.submission_id and s.status not in ('RECEIVED', 'ANALYZING')").update();
    }

    @Scheduled(fixedDelay = 3_600_000)
    public void forgetOldUsage() {
        jdbc.sql("delete from check_usage where at < now() - interval '48 hours'").update();
    }

    public SubmissionView get(UUID userId, UUID id) {
        return jdbc.sql("select * from submission where id = ? and user_id = ?").params(id, userId).query(this::view).optional().orElseThrow(ApiException::notFound);
    }

    public QuestionAnswer ask(UUID userId, UUID id, String question, String locale) {
        SubmissionView s = get(userId, id);
        if (s.analysis() == null || s.content() == null) throw new ApiException(ErrorCode.INVALID_STATE);
        return questions.answer(s.content(), s.analysis(), question, locale, Hashes.hmac(userId.toString(), pepper));
    }

    public PageResult<SubmissionSummary> list(UUID userId, int page, int size, String risk) {
        String filter = " from submission where user_id = :u and (cast(:r as text) is null or risk = :r)";
        long total = jdbc.sql("select count(*)" + filter).param("u", userId).param("r", risk).query(Long.class).single();
        var items = jdbc.sql("select *" + filter + " order by created_at desc limit :l offset :o").param("u", userId).param("r", risk).param("l", size).param("o", (long) page * size)
            .query((r, n) -> {
                String content = r.getString("content");
                String k = r.getString("risk");
                return new SubmissionSummary(r.getObject("id", UUID.class), Kind.valueOf(r.getString("kind")), content == null ? null : content.substring(0, Math.min(140, content.length())),
                    Status.valueOf(r.getString("status")), k == null ? null : Risk.valueOf(k), r.getString("category"), r.getObject("campaign_id", UUID.class), r.getString("campaign_name"), r.getBoolean("duplicate"), r.getTimestamp("created_at").toInstant());
            }).list();
        return new PageResult<>(items, total, page, size);
    }

    public void delete(UUID userId, UUID id) {
        if (jdbc.sql("delete from submission where id = ? and user_id = ?").params(id, userId).update() == 0) throw ApiException.notFound();
    }

    public Optional<AdminSubmission> review(UUID id) {
        return jdbc.sql("select * from submission where id = ?").param(id).query((r, n) -> {
            SubmissionView v = view(r, n);
            return new AdminSubmission(v.id(), v.kind(), v.content() == null ? null : Indicators.redact(v.content()), v.status(), v.analysis(), v.createdAt(), v.demo());
        }).optional();
    }

    record Shared(UUID userId, String risk, String category, String content) {}

    Optional<Shared> shared(UUID id) {
        return jdbc.sql("select user_id, risk, category, content from submission where id = ?").param(id).query((r, n) -> new Shared(r.getObject(1, UUID.class), r.getString(2), r.getString(3), r.getString(4))).optional();
    }
}
