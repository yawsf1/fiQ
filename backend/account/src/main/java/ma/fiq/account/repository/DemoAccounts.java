package ma.fiq.account.repository;



import java.util.Map;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import ma.fiq.common.Demo;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The invented people, families and banks of the demonstration. */
@Repository
@ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
public class DemoAccounts {
    private final JdbcClient jdbc;

    public DemoAccounts(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void createPeople() {
        if (jdbc.sql("select exists(select 1 from organization where id = ?)").param(Demo.ORG_BANK).query(Boolean.class).single()) return;
        for (Demo.User u : Demo.USERS) {
            jdbc.sql("insert into profile(user_id, email, name, language, region) values (?, ?, ?, ?, ?) on conflict (user_id) do update set region = excluded.region")
                .params(u.id(), u.email(), u.name(), u.language(), u.region()).update();
        }
        jdbc.sql("insert into family(id, name, owner_id) values (?, 'Bennis', ?) on conflict do nothing").params(Demo.FAMILY, Demo.SALMA.id()).update();
        for (var m : Map.of(Demo.SALMA, "NONE", Demo.FATIMA, "SUMMARY", Demo.KARIM, "FULL").entrySet()) {
            jdbc.sql("insert into family_member(family_id, user_id, share_level) values (?, ?, ?) on conflict do nothing").params(Demo.FAMILY, m.getKey().id(), m.getValue()).update();
        }
        jdbc.sql("insert into organization(id, name, sector, demo) values (?, 'Banque Atlas (démo)', 'BANK', true), (?, 'Souk Express (démo)', 'COMMERCE', true)").params(Demo.ORG_BANK, Demo.ORG_SHOP).update();
        member(Demo.ORG_BANK, Demo.NADIA, "OWNER");
        member(Demo.ORG_BANK, Demo.YASSIR, "DEVELOPER");
        member(Demo.ORG_SHOP, Demo.YASSIR, "OWNER");
        subscribe("USER", Demo.SALMA.id(), Demo.SALMA.id(), "FAMILY", 29, 2);
        subscribe("ORG", Demo.ORG_BANK, Demo.NADIA.id(), "BUSINESS", 499, 3);
    }

    /** Separate from the first demonstration data, so an installation that already has it gains the other banks and keeps its own records. */
    @Transactional
    public void createBanks() {
        familyAlert(Demo.FATIMA, "fatima-code", "ACCOUNT_TAKEOVER", null, 20);
        familyAlert(Demo.KARIM, "karim-job", "JOB_OFFER", "فرصة عمل من المنزل براتب 6000 درهم فالأسبوع. خلص 150 درهم ديال الملف فكاش بلوس 0600000023", 46);
        for (var bank : Demo.PARTNERS.entrySet()) {
            if (jdbc.sql("insert into organization(id, name, sector, demo) values (?, ?, 'BANK', true) on conflict do nothing").params(bank.getKey(), bank.getValue()).update() == 0) continue;
            member(bank.getKey(), Demo.NADIA, "OWNER");
            subscribe("ORG", bank.getKey(), Demo.NADIA.id(), "BUSINESS", 499, 3);
        }
    }

    /** Follows what each person agreed to share: Fatima only the warning, Karim the message too. */
    private void familyAlert(Demo.User user, String check, String category, String message, int hoursAgo) {
        jdbc.sql("insert into family_alert(id, family_id, user_id, submission_id, risk, category, message, created_at) select ?, ?, ?, ?, 'CONFIRMED_CAMPAIGN', ?, ?, now() - make_interval(hours => ?) where exists(select 1 from family_member where family_id = ? and user_id = ?) on conflict do nothing")
            .params(Demo.id("alert:" + check), Demo.FAMILY, user.id(), Demo.id("check:" + check), category, message, hoursAgo, Demo.FAMILY, user.id()).update();
    }

    private void member(UUID org, Demo.User user, String role) {
        jdbc.sql("insert into org_member(org_id, user_id, role) values (?, ?, ?)").params(org, user.id(), role).update();
    }

    private void subscribe(String type, UUID owner, UUID payer, String plan, int price, int months) {
        jdbc.sql("insert into subscription(id, owner_type, owner_id, plan, status, current_period_end, created_at) values (?, ?, ?, ?, 'ACTIVE', now() + interval '18 days', now() - make_interval(days => ?))")
            .params(UUID.randomUUID(), type, owner, plan, 30 * months).update();
        for (int i = months; i > 0; i--) {
            jdbc.sql("""
                insert into payment(id, idempotency_key, owner_type, owner_id, created_by, plan, reason, amount_mad, status, method, invoice_number, created_at, settled_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, 'SUCCEEDED', 'APPROVED', 'DEMO-' || extract(year from now())::int || '-' || nextval('invoice_seq'), now() - make_interval(days => ?), now() - make_interval(days => ?))""")
                .params(UUID.randomUUID(), "demo-" + owner + "-" + i, type, owner, payer, plan, i == months ? "SUBSCRIBE" : "RENEWAL", price, 30 * i - 18, 30 * i - 18).update();
        }
    }
}
