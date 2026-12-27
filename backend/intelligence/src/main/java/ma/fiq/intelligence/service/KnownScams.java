package ma.fiq.intelligence.service;

import java.util.List;
import java.util.Optional;
import ma.fiq.common.security.Hashes;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.text.ScamLibrary;
import ma.fiq.intelligence.model.Dto.KnownScam;
import ma.fiq.intelligence.repository.KnownScamRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Thousands of known scam messages, compared with every message checked, so fiQ recognises a scam before anyone here has
 * reported it. Always uses the built-in embedding: the library must work offline and cost nothing.
 */
@Service
public class KnownScams implements ApplicationRunner {
    /** Further away than this, the closest entry is often another kind of scam, and a wrong name is worse than none. */
    public static final double WORTH_NAMING = 0.74;
    /** More sentences teach more than more variants of one, and 48 (33,000 messages) exhausted the 384 MB given to PostgreSQL. */
    public static final int VARIANTS = 24;
    private static final Logger log = LoggerFactory.getLogger(KnownScams.class);

    private final KnownScamRepository library;
    private final TransactionTemplate tx;
    private final Embeddings embeddings = new Embeddings.Local();

    public KnownScams(KnownScamRepository library, TransactionTemplate tx) {
        this.library = library;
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
    public void load() {
        List<ScamLibrary.Entry> entries = ScamLibrary.scams(VARIANTS);
        var all = new StringBuilder(embeddings.model());
        entries.forEach(e -> all.append(e.family()).append(e.text()));
        String edition = Hashes.sha256(all.toString());
        library.lock();
        if (library.holds(edition)) return;
        library.clear();
        for (int from = 0; from < entries.size(); from += 500) {
            List<Object[]> rows = entries.subList(from, Math.min(from + 500, entries.size())).stream()
                .map(e -> new Object[] {edition, e.family(), e.category(), e.language(), e.text(), Embeddings.literal(embeddings.embed(Indicators.redact(e.text())))}).toList();
            library.add(rows);
        }
        log.info("Stored {} known scam messages", entries.size());
    }

    public Optional<KnownScam> closest(String text) {
        String vector = Embeddings.literal(embeddings.embed(text));
        return tx.execute(s -> library.closest(vector))
            .map(k -> new KnownScam(k.family(), k.category(), CampaignService.round(k.similarity()))).filter(k -> k.similarity() >= WORTH_NAMING);
    }
}
