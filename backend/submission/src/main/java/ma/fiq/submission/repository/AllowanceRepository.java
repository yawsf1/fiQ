package ma.fiq.submission.repository;



import java.util.Optional;
import ma.fiq.submission.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** How many questions a language model may still answer today. */
@Repository
public class AllowanceRepository {
    private final JdbcClient jdbc;

    public AllowanceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void forgetOld() {
        jdbc.sql("delete from ai_allowance where day < current_date - 1").update();
    }

    public Optional<Integer> take(String who, int limit) {
        return jdbc.sql("""
            insert into ai_allowance as a (who, day, used) values (:who, current_date, 1)
            on conflict (who, day) do update set used = a.used + 1 where a.used < :limit returning used""").param("who", who).param("limit", limit).query(Integer.class).optional();
    }
}
