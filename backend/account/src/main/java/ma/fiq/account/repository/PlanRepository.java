package ma.fiq.account.repository;



import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import ma.fiq.account.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PlanRepository {
    private final JdbcClient jdbc;

    public PlanRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static Plan planRow(ResultSet r, int n) throws SQLException {
        return new Plan(PlanCode.valueOf(r.getString("code")), OwnerType.valueOf(r.getString("audience")), r.getInt("price_mad"), r.getBoolean("custom"),
            r.getInt("daily_checks"), r.getInt("family_seats"), r.getInt("org_seats"), r.getInt("monthly_calls"));
    }

    public List<Plan> all() {
        return jdbc.sql("select * from plan order by position").query(PlanRepository::planRow).list();
    }

    public Plan get(PlanCode code) {
        return jdbc.sql("select * from plan where code = ?").param(code.name()).query(PlanRepository::planRow).single();
    }
}
