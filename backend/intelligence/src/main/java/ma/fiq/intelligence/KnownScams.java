package ma.fiq.intelligence;

import java.util.List;
import java.util.Optional;
import ma.fiq.common.security.Hashes;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.text.ScamLibrary;
import ma.fiq.intelligence.Dto.KnownScam;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Thousands of known scam messages, compared with every message checked, so fiQ recognises a scam before anyone here has
 * reported it. Always uses the built-in embedding: the library must work offline and cost nothing.
 */
@Service
public class KnownScams implements ApplicationRunner {
    /** Further away than this, the closest entry is often another kind of scam, and a wrong name is worse than none. */
    static final double WORTH_NAMING = 0.74;
    /** More sentences teach more than more variants of one, and 48 (33,000 messages) exhausted the 384 MB given to PostgreSQL. */
    static final int VARIANTS = 24;
    private static final Logger log = LoggerFactory.getLogger(KnownScams.class);

    private final JdbcClient jdbc;
    private final JdbcTemplate template;
    private final TransactionTemplate tx;
    private final Embeddings embeddings = new Embeddings.Local();

    KnownScams(JdbcClient jdbc, JdbcTemplate template, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.template = template;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        Thread.ofVirtual().name("known-scams").start(() -> {
            try {
                tx.executeWithoutResult(s -> load());
            } catch (RuntimeException e) {
                log.error("The library of known scams was not stored. fiQ works without it; restart the service to try again.", e);
            }
        });
    }

    /** Replaces the stored library when its content changed since the last start. */
    void load() {
        List<ScamLibrary.Entry> entries = ScamLibrary.scams(VARIANTS);
        var all = new StringBuilder(embeddings.model());
        entries.forEach(e -> all.append(e.family()).append(e.text()));
        String edition = Hashes.sha256(all.toString());
        jdbc.sql("select pg_advisory_xact_lock(7302)").query((r, n) -> 0).single();
        if (jdbc.sql("select exists(select 1 from known_scam where edition = ?)").param(edition).query(Boolean.class).single()) return;
        jdbc.sql("delete from known_scam").update();
        for (int from = 0; from < entries.size(); from += 500) {
            List<Object[]> rows = entries.subList(from, Math.min(from + 500, entries.size())).stream()
                .map(e -> new Object[] {edition, e.family(), e.category(), e.language(), e.text(), Embeddings.literal(embeddings.embed(Indicators.redact(e.text())))}).toList();
            template.batchUpdate("insert into known_scam(edition, family, category, language, text, embedding) values (?, ?, ?, ?, ?, ?::public.vector)", rows);
        }
        log.info("Stored {} known scam messages", entries.size());
    }

    Optional<KnownScam> closest(String text) {
        String vector = Embeddings.literal(embeddings.embed(text));
        return tx.execute(s -> {
            jdbc.sql("set local hnsw.ef_search = 200").update(); // the index is approximate, and 40 candidates missed closer entries
            return jdbc.sql("select family, category, 1 - (embedding <=> ?::public.vector) as similarity from known_scam order by embedding <=> ?::public.vector limit 1").params(vector, vector)
                .query((r, n) -> new KnownScam(r.getString(1), r.getString(2), CampaignService.round(r.getDouble(3)))).optional().filter(k -> k.similarity() >= WORTH_NAMING);
        });
    }
}
