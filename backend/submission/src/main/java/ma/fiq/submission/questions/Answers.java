package ma.fiq.submission.questions;

import java.util.List;
import ma.fiq.submission.Dto.AiSaving;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Counts answers given, so the share that needed a paid model is a measured figure. Holds numbers only, never who asked what. */
@Component
public class Answers {
    public static final String CHECK = "CHECK";
    public static final String QUESTION = "QUESTION";
    private final JdbcClient jdbc;

    Answers(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void count(String kind) {
        jdbc.sql("insert into answer_count as a (day, kind, n) values (current_date, ?, 1) on conflict (day, kind) do update set n = a.n + 1").param(kind).update();
    }

    public List<AiSaving> lastWeek() {
        return jdbc.sql("""
            select k.kind, coalesce((select sum(n) from answer_count c where c.kind = k.kind and c.day > current_date - 7), 0), count(a.id), coalesce(sum(a.input_tokens + a.output_tokens), 0)
            from (values ('CHECK', 'scam-%'), ('QUESTION', 'question-%')) k(kind, prompt)
            left join ai_call a on a.prompt_version like k.prompt and a.outcome <> 'RATE_LIMITED' and a.at >= greatest(current_date - 6, (select min(day) from answer_count where kind = k.kind)) group by k.kind order by k.kind""")
            .query((r, n) -> new AiSaving(r.getString(1), r.getLong(2), r.getLong(3), r.getLong(4))).list();
    }

    @Scheduled(fixedDelay = 3_600_000)
    void forget() {
        jdbc.sql("delete from ai_allowance where day < current_date - 1").update();
        jdbc.sql("delete from answer_count where day < current_date - 60").update();
    }
}
