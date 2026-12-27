package ma.fiq.protection.repository;



import java.util.List;
import java.util.Map;
import java.util.UUID;
import ma.fiq.common.Demo;
import ma.fiq.common.events.Events;
import ma.fiq.protection.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class NotificationRepository {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    public NotificationRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void add(Events.Notify n, Map<String, String> params, String path) {
        jdbc.sql("insert into notification(id, user_id, template, category, params, link) values (?, ?, ?, ?, ?::jsonb, ?)")
            .params(UUID.randomUUID(), n.userId(), n.template(), n.category(), json.writeValueAsString(params), path).update();
    }

    public void addDelivery(String template, String status) {
        jdbc.sql("insert into email_delivery(id, template, status) values (?, ?, ?)").params(UUID.randomUUID(), template, status).update();
    }

    public List<NotificationView> latest(UUID userId) {
        return jdbc.sql("select * from notification where user_id = ? order by created_at desc limit 40").param(userId)
            .query((r, n) -> new NotificationView(r.getObject("id", UUID.class), r.getString("template"), r.getString("category"), json.readValue(r.getString("params"), new TypeReference<Map<String, String>>() {}),
                r.getString("link"), r.getTimestamp("read_at") != null, r.getTimestamp("created_at").toInstant())).list();
    }

    public int unread(UUID userId) {
        return jdbc.sql("select count(*) from notification where user_id = ? and read_at is null").param(userId).query(Integer.class).single();
    }

    public int read(UUID userId, UUID id) {
        return jdbc.sql("update notification set read_at = coalesce(read_at, now()) where id = ? and user_id = ?").params(id, userId).update();
    }

    public void readAll(UUID userId) {
        jdbc.sql("update notification set read_at = now() where user_id = ? and read_at is null").param(userId).update();
    }

    public void createDemo() {
        jdbc.sql("insert into notification(id, user_id, template, category, params, link, created_at) values (?, ?, 'campaign-verified', 'CAMPAIGN', '{\"campaign\":\"Colis en attente\"}'::jsonb, ?, now() - interval '5 hours') on conflict do nothing")
            .params(Demo.id("notification:1"), Demo.SALMA.id(), "/radar/" + Demo.id("campaign:parcel")).update();
    }
}
