package ma.fiq.account.repository;



import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import ma.fiq.common.Region;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ProfileRepository {
    private final JdbcClient jdbc;

    public ProfileRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public static Profile profileRow(ResultSet r, int n) throws SQLException {
        String region = r.getString("region");
        return new Profile(r.getObject("user_id", UUID.class), r.getString("email"), r.getString("name"), r.getString("language"), r.getString("theme"),
            region == null ? null : Region.valueOf(region), r.getBoolean("contribute"), r.getBoolean("email_alerts"), r.getBoolean("campaign_alerts"));
    }

    public record Target(UUID userId, String language) {}

    public void create(UUID id, String email, String name, String language) {
        jdbc.sql("insert into profile(user_id, email, name, language) values (?, ?, ?, ?) on conflict (user_id) do nothing").params(id, email, name, language).update();
    }

    public Optional<Profile> find(UUID userId) {
        return jdbc.sql("select * from profile where user_id = ?").param(userId).query(ProfileRepository::profileRow).optional();
    }

    public Profile get(UUID userId) {
        return jdbc.sql("select * from profile where user_id = ?").param(userId).query(ProfileRepository::profileRow).single();
    }

    public void update(UUID userId, ProfileRequest r) {
        jdbc.sql("update profile set name = ?, language = ?, theme = ?, region = ?, contribute = ?, email_alerts = ?, campaign_alerts = ? where user_id = ?")
            .params(r.name().strip(), r.language(), r.theme(), r.region() == null ? null : r.region().name(), r.contribute(), r.emailAlerts(), r.campaignAlerts(), userId).update();
    }

    public Optional<String> nameOf(UUID userId) {
        return jdbc.sql("select name from profile where user_id = ?").param(userId).query(String.class).optional();
    }

    public Optional<Target> target(String email) {
        return jdbc.sql("select user_id, language from profile where email = ?").param(email)
            .query((r, n) -> new Target(r.getObject(1, UUID.class), r.getString(2))).optional();
    }

    public Optional<Contribution> contribution(UUID userId) {
        return jdbc.sql("select region, contribute from profile where user_id = ?").param(userId).query((r, n) -> new Contribution(r.getString(1), r.getBoolean(2))).optional();
    }

    public List<Receiver> staffOf(UUID orgId) {
        return jdbc.sql("select p.user_id, case when p.email_alerts then p.email end, p.language from org_member o join profile p on p.user_id = o.user_id where o.org_id = ? and o.role in ('OWNER', 'ADMIN', 'ANALYST')").param(orgId)
            .query((r, n) -> new Receiver(r.getObject(1, UUID.class), r.getString(2), r.getString(3))).list();
    }

    public List<Receiver> wantingCampaignAlerts(List<UUID> reporterIds) {
        return jdbc.sql("select user_id, case when email_alerts then email end, language from profile where campaign_alerts and user_id in (:ids)").param("ids", reporterIds)
            .query((r, n) -> new Receiver(r.getObject(1, UUID.class), r.getString(2), r.getString(3))).list();
    }
}
