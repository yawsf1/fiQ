package ma.fiq.intelligence.repository;



import java.util.List;
import java.util.Optional;
import ma.fiq.intelligence.model.Dto.KnownScam;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** fiQ's own library of known scams, stored so that PostgreSQL can search it by likeness. */
@Repository
public class KnownScamRepository {
    private final JdbcClient jdbc;
    private final JdbcTemplate template;

    public KnownScamRepository(JdbcClient jdbc, JdbcTemplate template) {
        this.jdbc = jdbc;
        this.template = template;
    }

    public void lock() {
        jdbc.sql("select pg_advisory_xact_lock(7302)").query((r, n) -> 0).single();
    }

    public boolean holds(String edition) {
        return jdbc.sql("select exists(select 1 from known_scam where edition = ?)").param(edition).query(Boolean.class).single();
    }

    public void clear() {
        jdbc.sql("delete from known_scam").update();
    }

    /** Many rows at once: edition, family, category, language, text and vector. */
    public void add(List<Object[]> rows) {
        template.batchUpdate("insert into known_scam(edition, family, category, language, text, embedding) values (?, ?, ?, ?, ?, ?::public.vector)", rows);
    }

    /** Call it inside a transaction: the setting only lasts that long. */
    public Optional<KnownScam> closest(String vector) {
        jdbc.sql("set local hnsw.ef_search = 200").update(); // the index is approximate, and 40 candidates missed closer entries
        return jdbc.sql("select family, category, 1 - (embedding <=> ?::public.vector) as similarity from known_scam order by embedding <=> ?::public.vector limit 1").params(vector, vector)
            .query((r, n) -> new KnownScam(r.getString(1), r.getString(2), r.getDouble(3))).optional();
    }
}
