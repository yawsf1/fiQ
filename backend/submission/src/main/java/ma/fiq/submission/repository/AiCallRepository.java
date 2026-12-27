package ma.fiq.submission.repository;



import java.util.List;
import ma.fiq.submission.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.web.bind.annotation.*;

/** What each call to a language model cost. Holds no text. */
@Repository
public class AiCallRepository {
    private final JdbcClient jdbc;

    public AiCallRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Stat(String provider, long calls, long failures, long latency, long in, long out) {}

    public List<Stat> lastDay() {
        return jdbc.sql("select provider, count(*), count(*) filter (where outcome <> 'OK'), coalesce(avg(latency_ms), 0)::bigint, coalesce(sum(input_tokens), 0), coalesce(sum(output_tokens), 0) from ai_call where at > now() - interval '24 hours' group by provider")
            .query((r, n) -> new Stat(r.getString(1), r.getLong(2), r.getLong(3), r.getLong(4), r.getLong(5), r.getLong(6))).list();
    }

    public void add(String provider, String model, String version, String outcome, int ms, int in, int out) {
        jdbc.sql("insert into ai_call(provider, model, prompt_version, outcome, latency_ms, input_tokens, output_tokens) values (?, ?, ?, ?, ?, ?, ?)")
            .params(provider, model, version, outcome, ms, in, out).update();
    }
}
