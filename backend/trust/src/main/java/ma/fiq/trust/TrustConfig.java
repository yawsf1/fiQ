package ma.fiq.trust;

import java.time.Duration;
import java.util.UUID;
import ma.fiq.common.Demo;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.client.ServiceClients;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Inbox;
import ma.fiq.common.events.Messaging;
import ma.fiq.common.security.Hashes;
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
class TrustConfig {
    @Bean
    ServiceClient accountClient(ServiceClients clients, @Value("${fiq.services.account}") String url) {
        return clients.to("account", url, Duration.ofSeconds(2));
    }

    @Bean
    ServiceClient intelligenceClient(ServiceClients clients, @Value("${fiq.services.intelligence}") String url) {
        return clients.to("intelligence", url, Duration.ofSeconds(2));
    }

    @Bean
    Declarables entitlementQueue() {
        return Messaging.queue("trust.entitlements", Events.ENTITLEMENTS_CHANGED);
    }

    @Bean
    Declarables reputationQueue() {
        return Messaging.queue("trust.reputation", Events.INDICATOR_CHANGED, Events.CAMPAIGN_CHANGED);
    }

    /** Three years of synthetic payments for four invented banks that joined one after the other. The seeded keys have no usable secret. */
    @Bean
    @ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
    ApplicationRunner demoTrust(JdbcClient jdbc, TransactionTemplate tx) {
        return args -> tx.executeWithoutResult(s -> {
            UUID newest = Demo.PARTNERS.keySet().iterator().next();
            if (jdbc.sql("select exists(select 1 from api_key where org_id = ? and demo)").param(newest).query(Boolean.class).single()) return;
            // An earlier version seeded one small month for this bank: replace those synthetic rows, touch nothing else.
            jdbc.sql("delete from trust_check where org_id = ? and demo").param(Demo.ORG_BANK).update();
            jdbc.sql("delete from monthly_usage where org_id = ?").param(Demo.ORG_BANK).update();
            jdbc.sql("select setseed(0.36)").query((r, n) -> 0).list();
            bank(jdbc, Demo.ORG_BANK, "core", 1095, 170_000);
            int joined = 800;
            for (UUID partner : Demo.PARTNERS.keySet()) {
                bank(jdbc, partner, partner.toString(), joined, joined * 130);
                joined -= 250;
            }
        });
    }

    private static void bank(JdbcClient jdbc, UUID org, String name, int days, int payments) {
        UUID key = Demo.id("key:" + name);
        jdbc.sql("insert into api_key(id, org_id, name, prefix, secret_hash, scopes, created_by, created_at, last_used_at, demo) values (?, ?, 'Core banking (démo)', ?, ?, ?, ?, now() - make_interval(days => ?), now() - interval '2 hours', true) on conflict (id) do update set created_at = excluded.created_at")
            .params(key, org, "fiq_" + Hashes.sha256(name).substring(0, 8), Hashes.randomToken(), new String[] {"CHECKS", "TRANSACTIONS"}, Demo.NADIA.id(), days).update();
        // sqrt makes volume grow in a straight line from the day the bank joined.
        jdbc.sql("""
            insert into trust_check(id, org_id, key_id, kind, subject, verdict, score, amount_mad, latency_ms, decision, counts, demo, at)
            select md5(:name || n)::uuid, :org, :key, case when transfer then 'TRANSACTION' else 'PHONE' end,
                   case when transfer then '999 ' || (100 + floor(random() * 800)::int) || ' •••• ' || (1000 + floor(random() * 8999)::int) else '+2126000' || (10000 + floor(random() * 89999)::int) end,
                   v, case v when 'CAUTION' then 0.4 when 'HIGH_RISK' then 0.78 when 'CONFIRMED_CAMPAIGN' then 0.95 else 0 end,
                   case when transfer then 50 * (1 + floor(-ln(1 - random()) * 22)::int) end, 6 + floor(random() * 34)::int,
                   case when not transfer then null when v in ('HIGH_RISK', 'CONFIRMED_CAMPAIGN') then 'HOLD' when v = 'CAUTION' then 'WARN' else 'ALLOW' end, true, true,
                   now() - make_interval(secs => 600 + 86400.0 * :days * (1 - sqrt(random())))
            from (select n, random() < 0.9 as transfer, case when p < 0.971 then 'NO_KNOWN_RISK' when p < 0.988 then 'CAUTION' when p < 0.996 then 'HIGH_RISK' else 'CONFIRMED_CAMPAIGN' end as v
                  from (select n, random() as p from generate_series(1, :payments) n) a) b""")
            .param("name", "check:" + name).param("org", org).param("key", key).param("days", days).param("payments", payments).update();
        jdbc.sql("insert into monthly_usage(org_id, month, used) select org_id, date_trunc('month', at)::date, count(*) from trust_check where org_id = ? group by 1, 2 on conflict (org_id, month) do update set used = excluded.used").param(org).update();
        jdbc.sql("""
            insert into payment_alert(id, org_id, beneficiary, subject, verdict, payments, amount_mad, last_paid, outcome, handled_by, handled_at, demo, created_at)
            select md5(:name || 'alert' || n)::uuid, :org, 'demo:' || n, '999 ' || (100 + n * 7 % 800) || ' •••• ' || (1000 + n * 137 % 8999), case when n % 3 = 0 then 'HIGH_RISK' else 'CONFIRMED_CAMPAIGN' end, 1 + n % 4, 900 + n * 370 % 9000, at - interval '5 hours',
                   case when n < 3 then null else (array['RECALLED', 'CONTACTED', 'CONTACTED', 'DISMISSED'])[1 + n % 4] end, case when n < 3 then null else :who end, case when n < 3 then null else at + interval '40 minutes' end, true, at
            from (select n, now() - make_interval(hours => 3 + n * 21 * :days / 1095) as at from generate_series(1, :days / 12) n) x""").param("name", name).param("org", org).param("days", days).param("who", Demo.NADIA.name()).update();
    }
}

@Component
class TrustListeners {
    private final Inbox inbox;
    private final Organizations organizations;
    private final JsonCache cache;
    private final TrustService trust;

    TrustListeners(Inbox inbox, Organizations organizations, JsonCache cache, TrustService trust) {
        this.trust = trust;
        this.inbox = inbox;
        this.organizations = organizations;
        this.cache = cache;
    }

    @RabbitListener(queues = "trust.entitlements")
    void entitlements(Message m) {
        inbox.handle(m, "trust.entitlements", Events.EntitlementsChanged.class, e -> {
            if (e.ownerType().equals("ORG")) organizations.forget(e.ownerId());
        });
    }

    /** Forget first, outside the transaction, so the second look below does not read the old reputation. */
    @RabbitListener(queues = "trust.reputation")
    void reputation(Message m) {
        cache.evict("public:");
        if (inbox.read(m).type().equals(Events.INDICATOR_CHANGED)) inbox.handle(m, "trust.reputation", Events.IndicatorChanged.class, trust::reconsider);
    }
}
