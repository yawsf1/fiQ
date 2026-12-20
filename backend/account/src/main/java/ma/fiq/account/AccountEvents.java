package ma.fiq.account;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ma.fiq.common.Demo;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.client.ServiceClients;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Inbox;
import ma.fiq.common.events.Messaging;
import ma.fiq.common.events.Outbox;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
class AccountConfig {
    @Bean
    ServiceClient submissionClient(ServiceClients clients, @Value("${fiq.services.submission}") String url) {
        return clients.to("submission", url, Duration.ofSeconds(3));
    }

    @Bean
    Declarables accountQueues() {
        return Messaging.queue("account.users", Events.USER_REGISTERED);
    }

    @Bean
    Declarables billingQueues() {
        return Messaging.queue("account.payment-simulator", Events.PAYMENT_PROCESSING);
    }

    @Bean
    Declarables familyQueues() {
        return Messaging.queue("account.family-alerts", Events.SUBMISSION_ANALYZED);
    }

    /** Notifies reporters only if they asked for campaign alerts; preferences live here. */
    @Bean
    Declarables campaignQueues() {
        return Messaging.queue("account.campaign-alerts", Events.REPORTERS_ALERTED);
    }

    @Bean
    Declarables bankQueues() {
        return Messaging.queue("account.payment-alerts", Events.PAYMENTS_AT_RISK);
    }

    @Bean
    @org.springframework.core.annotation.Order(1)
    @ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
    ApplicationRunner demoAccounts(JdbcClient jdbc, TransactionTemplate tx) {
        return args -> tx.executeWithoutResult(s -> {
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
            member(jdbc, Demo.ORG_BANK, Demo.NADIA, "OWNER");
            member(jdbc, Demo.ORG_BANK, Demo.YASSIR, "DEVELOPER");
            member(jdbc, Demo.ORG_SHOP, Demo.YASSIR, "OWNER");
            subscribe(jdbc, "USER", Demo.SALMA.id(), Demo.SALMA.id(), "FAMILY", 29, 2);
            subscribe(jdbc, "ORG", Demo.ORG_BANK, Demo.NADIA.id(), "BUSINESS", 499, 3);
        });
    }

    /** Separate from the first demonstration data, so an installation that already has it gains the other banks and keeps its own records. */
    @Bean
    @org.springframework.core.annotation.Order(2)
    @ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
    ApplicationRunner demoBanks(JdbcClient jdbc, TransactionTemplate tx) {
        return args -> tx.executeWithoutResult(s -> {
            familyAlert(jdbc, Demo.FATIMA, "fatima-code", "ACCOUNT_TAKEOVER", null, 20);
            familyAlert(jdbc, Demo.KARIM, "karim-job", "JOB_OFFER", "فرصة عمل من المنزل براتب 6000 درهم فالأسبوع. خلص 150 درهم ديال الملف فكاش بلوس 0600000023", 46);
            for (var bank : Demo.PARTNERS.entrySet()) {
                if (jdbc.sql("insert into organization(id, name, sector, demo) values (?, ?, 'BANK', true) on conflict do nothing").params(bank.getKey(), bank.getValue()).update() == 0) continue;
                member(jdbc, bank.getKey(), Demo.NADIA, "OWNER");
                subscribe(jdbc, "ORG", bank.getKey(), Demo.NADIA.id(), "BUSINESS", 499, 3);
            }
        });
    }

    /** Follows what each person agreed to share: Fatima only the warning, Karim the message too. */
    private static void familyAlert(JdbcClient jdbc, Demo.User user, String check, String category, String message, int hoursAgo) {
        jdbc.sql("insert into family_alert(id, family_id, user_id, submission_id, risk, category, message, created_at) select ?, ?, ?, ?, 'CONFIRMED_CAMPAIGN', ?, ?, now() - make_interval(hours => ?) where exists(select 1 from family_member where family_id = ? and user_id = ?) on conflict do nothing")
            .params(Demo.id("alert:" + check), Demo.FAMILY, user.id(), Demo.id("check:" + check), category, message, hoursAgo, Demo.FAMILY, user.id()).update();
    }

    private static void member(JdbcClient jdbc, UUID org, Demo.User user, String role) {
        jdbc.sql("insert into org_member(org_id, user_id, role) values (?, ?, ?)").params(org, user.id(), role).update();
    }

    private static void subscribe(JdbcClient jdbc, String type, UUID owner, UUID payer, String plan, int price, int months) {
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

@Component
class AccountListeners {
    private final Inbox inbox;
    private final AccountService accounts;
    private final BillingService billing;
    private final FamilyService families;
    private final Outbox outbox;
    private final JdbcClient jdbc;

    AccountListeners(Inbox inbox, AccountService accounts, BillingService billing, FamilyService families, Outbox outbox, JdbcClient jdbc) {
        this.inbox = inbox;
        this.accounts = accounts;
        this.billing = billing;
        this.families = families;
        this.outbox = outbox;
        this.jdbc = jdbc;
    }

    @RabbitListener(queues = "account.users")
    void registered(Message m) {
        inbox.handle(m, "account.users", Events.UserRegistered.class, e -> accounts.createProfile(e.userId(), e.email(), e.name(), e.language()));
    }

    @RabbitListener(queues = "account.payment-simulator")
    void payment(Message m) {
        inbox.handle(m, "account.payment-simulator", Events.PaymentProcessing.class, e -> billing.settle(e.paymentId()));
    }

    @RabbitListener(queues = "account.family-alerts")
    void analyzed(Message m) {
        inbox.handle(m, "account.family-alerts", Events.SubmissionAnalyzed.class, families::onAnalyzed);
    }

    @RabbitListener(queues = "account.payment-alerts")
    void paymentsAtRisk(Message m) {
        inbox.handle(m, "account.payment-alerts", Events.PaymentsAtRisk.class, e -> {
            record Receiver(UUID id, String email, String language) {}
            List<Receiver> receivers = jdbc.sql("select p.user_id, case when p.email_alerts then p.email end, p.language from org_member o join profile p on p.user_id = o.user_id where o.org_id = ? and o.role in ('OWNER', 'ADMIN', 'ANALYST')").param(e.orgId())
                .query((r, n) -> new Receiver(r.getObject(1, UUID.class), r.getString(2), r.getString(3))).list();
            for (Receiver r : receivers) {
                outbox.publish(Events.NOTIFY, new Events.Notify(r.id, r.email, r.language, "payments-at-risk", "ORGANIZATION", Map.of("indicator", e.subject(), "target", String.valueOf(e.payments())), "/org/" + e.orgId() + "/alerts"));
            }
        });
    }

    @RabbitListener(queues = "account.campaign-alerts")
    void campaign(Message m) {
        inbox.handle(m, "account.campaign-alerts", Events.CampaignVerified.class, e -> {
            if (e.reporterIds().isEmpty()) return;
            record Receiver(UUID id, String email, String language) {}
            List<Receiver> receivers = jdbc.sql("select user_id, case when email_alerts then email end, language from profile where campaign_alerts and user_id in (:ids)").param("ids", e.reporterIds())
                .query((r, n) -> new Receiver(r.getObject(1, UUID.class), r.getString(2), r.getString(3))).list();
            for (Receiver r : receivers) {
                outbox.publish(Events.NOTIFY, new Events.Notify(r.id, r.email, r.language, "campaign-verified", "CAMPAIGN", Map.of("campaign", e.name()), "/radar/" + e.campaignId()));
            }
        });
    }
}
