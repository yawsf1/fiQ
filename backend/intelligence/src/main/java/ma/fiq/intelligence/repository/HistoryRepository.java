package ma.fiq.intelligence.repository;



import java.util.List;
import java.util.UUID;
import ma.fiq.intelligence.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Who decided what. Nothing here is ever changed or removed by the application. */
@Repository
public class HistoryRepository {
    private final JdbcClient jdbc;

    public HistoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void add(String type, UUID id, String action, String actor, String note) {
        jdbc.sql("insert into history(target_type, target_id, action, actor, note) values (?, ?, ?, ?, ?)").params(type, id, action, actor, note).update();
    }

    /** The latest first; of one campaign, report or indicator, or of everything when {@code type} is null. */
    public List<HistoryItem> latest(String type, UUID id) {
        String sql = "select target_type, target_id, action, actor, note, at from history" + (type == null ? "" : " where target_type = :t and target_id = :i") + " order by at desc, id desc limit 60";
        var q = jdbc.sql(sql);
        if (type != null) q = q.param("t", type).param("i", id);
        return q.query((r, n) -> new HistoryItem(r.getString(1), r.getObject(2, UUID.class), r.getString(3), r.getString(4), r.getString(5), r.getTimestamp(6).toInstant())).list();
    }
}
