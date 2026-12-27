package ma.fiq.identity.repository;

import java.util.List;
import java.util.UUID;
import ma.fiq.identity.model.Dto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SecurityEventRepository {
    private final JdbcClient jdbc;

    public SecurityEventRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Dto.SecurityEventView> recent(UUID userId) {
        return jdbc.sql("select type, ip, agent, at from security_event where user_id = ? order by at desc limit 30").param(userId)
            .query((rs, n) -> new Dto.SecurityEventView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant())).list();
    }

    public void add(UUID userId, String type, String ip, String agent) {
        jdbc.sql("insert into security_event(user_id, type, ip, agent) values (?, ?, ?, ?)")
            .params(userId, type, ip, agent == null ? null : agent.substring(0, Math.min(agent.length(), 160))).update();
    }
}
