package ma.fiq.trust;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import ma.fiq.common.TestData;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.security.InternalTokens;
import ma.fiq.trust.model.Dto.*;
import ma.fiq.trust.service.KeyService;
import ma.fiq.trust.service.NetworkService;
import ma.fiq.trust.service.Organizations;
import ma.fiq.trust.service.TrustService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"fiq.outbox.delay=3600000", "spring.rabbitmq.listener.simple.auto-startup=false"})
@AutoConfigureMockMvc
class TrustIT {
    private static final String CLEAN = "999780000000000000009902";
    @Autowired KeyService keys;
    @Autowired TrustService trust;
    @Autowired NetworkService network;
    @Autowired ma.fiq.common.cache.JsonCache cache;
    @org.springframework.beans.factory.annotation.Value("${fiq.pepper}") String pepper;
    @Autowired JdbcClient jdbc;
    @Autowired MockMvc mvc;
    @Autowired InternalTokens tokens;
    @MockitoBean Organizations organizations;
    @MockitoBean(name = "intelligenceClient") ServiceClient intelligence;
    private final UUID org = UUID.randomUUID();

    @BeforeEach
    void signIn() {
        var a = TestData.person();
        var jwt = tokens.decoder().decode(tokens.forUser(a.id(), a.email(), a.name(), a.roles()));
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        when(organizations.entitlements(any())).thenReturn(new Organizations.Entitlements("SANDBOX", 5));
        knows(0, null);
    }

    private void knows(double reputation, String campaignStatus) {
        var known = reputation == 0 ? List.<TrustService.Known>of() : List.of(new TrustService.Known("x", reputation, 4, "REPORTED"));
        var campaign = campaignStatus == null ? null : new TrustService.Campaign(UUID.randomUUID(), "Camp", campaignStatus, 1);
        var answer = new TrustService.Assessment(known, campaign);
        when(intelligence.call(any())).thenReturn(answer);
        when(intelligence.callOr(any(), any())).thenReturn(answer);
    }

    private static TransactionRequest pay(String rib, String payer) {
        return new TransactionRequest(rib, null, 500, payer);
    }

    private static String account() {
        return ma.fiq.common.Demo.rib("999" + String.format("%019d", java.util.concurrent.ThreadLocalRandom.current().nextLong(1_000_000_000_000_000_000L)));
    }

    /** A client of a new bank on a paid plan. */
    private KeyService.Client bank() {
        return keys.authenticate(keys.create(UUID.randomUUID(), "k", Set.of(Scope.TRANSACTIONS), null, false, List.of()).secret());
    }

    private void paidPlan() {
        when(organizations.entitlements(any())).thenReturn(new Organizations.Entitlements("BUSINESS", 5000));
    }

    private NewKey key(Scope... scopes) {
        return keys.create(org, "k", Set.of(scopes), null, false, List.of());
    }

    private static void fails(ErrorCode code, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code).isEqualTo(code));
    }

    @Test
    void aKeyLimitedToTheServersOfABankIsUselessElsewhere() {
        UUID org = UUID.randomUUID();
        String secret = keys.create(org, "Core banking", Set.of(Scope.CHECKS), null, false, List.of("196.200.10.0/24", "2001:db8::7")).secret();
        assertThat(keys.admit(secret, Scope.CHECKS, "196.200.10.9").orgId()).isEqualTo(org);
        assertThat(keys.admit(secret, Scope.CHECKS, "2001:db8::7").orgId()).isEqualTo(org);
        for (String elsewhere : new String[] {"196.200.11.9", "2001:db8::8", null}) {
            assertThatThrownBy(() -> keys.admit(secret, Scope.CHECKS, elsewhere)).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code).isEqualTo(ErrorCode.ACCESS_DENIED));
        }
        for (String wrong : new String[] {"bank.example", "196.200.10.0/99", "anything"}) {
            assertThatThrownBy(() -> keys.create(org, "k", Set.of(Scope.CHECKS), null, false, List.of(wrong))).isInstanceOf(ApiException.class);
        }
        var fresh = keys.rotate(org, keys.list(org).getFirst().id());
        assertThat(fresh.key().allowedAddresses()).as("a replacement keeps the limits").containsExactly("196.200.10.0/24", "2001:db8::7");
    }

    @Test
    void aKeyIsShownOnceAndStoredAsAFingerprint() {
        NewKey k = key(Scope.CHECKS);
        assertThat(jdbc.sql("select secret_hash from api_key where id = ?").param(k.key().id()).query(String.class).single()).doesNotContain(k.secret().substring(13));
        assertThat(keys.authenticate(k.secret()).orgId()).isEqualTo(org);
        fails(ErrorCode.INVALID_API_KEY, () -> keys.authenticate(k.secret().substring(0, 55) + "x"));
        keys.revoke(org, k.key().id());
        fails(ErrorCode.INVALID_API_KEY, () -> keys.authenticate(k.secret()));
        fails(ErrorCode.NOT_FOUND, () -> keys.revoke(UUID.randomUUID(), k.key().id()));
    }

    @Test
    void replacingAKeyLeavesOneDayToSwitch() {
        NewKey old = key(Scope.CHECKS);
        NewKey fresh = keys.rotate(org, old.key().id());
        keys.authenticate(old.secret());
        keys.authenticate(fresh.secret());
        jdbc.sql("update api_key set expires_at = expires_at - interval '25 hours' where id = ?").param(old.key().id()).update();
        fails(ErrorCode.INVALID_API_KEY, () -> keys.authenticate(old.secret()));
    }

    @Test
    void parallelCallsCannotPassTheQuota() throws Exception {
        var client = keys.authenticate(key(Scope.CHECKS).secret());
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            long served = IntStream.range(0, 20).mapToObj(i -> pool.submit(() -> {
                try {
                    trust.check(client, new CheckRequest(ma.fiq.common.text.Indicators.Type.PHONE, "0600000099"));
                    return 1;
                } catch (ApiException e) {
                    assertThat(e.code).isEqualTo(ErrorCode.QUOTA_EXCEEDED);
                    return 0;
                }
            })).toList().stream().mapToInt(f -> {
                try {
                    return f.get();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).sum();
            assertThat(served).isEqualTo(5);
        }
        assertThat(trust.quota(org).used()).isEqualTo(5);
    }

    @Test
    void decisionsFollowTheEvidence() {
        var client = keys.authenticate(key(Scope.TRANSACTIONS).secret());
        assertThat(trust.assess(client, pay(CLEAN, null)).decision()).isEqualTo(Decision.ALLOW);
        knows(0, "VERIFIED");
        var rib = "999780000000000000001754"; // another account, so the shared cache does not answer
        var held = trust.assess(client, pay(rib, null));
        assertThat(held.decision()).isEqualTo(Decision.HOLD);
        assertThat(held.verdict()).isEqualTo(Verdict.CONFIRMED_CAMPAIGN);
        assertThat(jdbc.sql("select string_agg(subject, ',') from trust_check where org_id = ?").param(org).query(String.class).single()).doesNotContain(rib).doesNotContain(CLEAN);
    }

    @Test
    void strangersInThreeBanksMakeTheFourthPayerStopAndConfirm() {
        paidPlan();
        String rib = account();
        for (int i = 0; i < 3; i++) assertThat(trust.assess(bank(), pay(rib, "customer")).decision()).as("payment %d looks normal alone", i + 1).isEqualTo(Decision.ALLOW);
        var fourth = trust.assess(bank(), new TransactionRequest(rib, null, 50_000, "customer"));
        assertThat(fourth.decision()).as("a pattern asks, it never blocks, whatever the amount").isEqualTo(Decision.WARN);
        assertThat(fourth.reasons()).containsExactly(new Reason("UNUSUAL_PAYMENTS", null, null, 3, 3));
    }

    @Test
    void aBusyShopAFewBanksOrFreeSandboxesAreNotAPattern() {
        paidPlan();
        String oneBank = account();
        var client = bank();
        for (int i = 0; i < 6; i++) assertThat(trust.assess(client, pay(oneBank, "customer " + i)).decision()).isEqualTo(Decision.ALLOW);

        String shop = account();
        trust.assess(client, pay(shop, "first"));
        jdbc.sql("update trust_check set at = now() - interval '5 days' where beneficiary = (select beneficiary from trust_check order by at desc limit 1)").update();
        for (int i = 0; i < 5; i++) assertThat(trust.assess(bank(), pay(shop, "x")).decision()).as("known for days").isEqualTo(Decision.ALLOW);

        when(organizations.entitlements(any())).thenReturn(new Organizations.Entitlements("SANDBOX", 100));
        String invented = account();
        for (int i = 0; i < 5; i++) assertThat(trust.assess(bank(), pay(invented, "x")).decision()).isEqualTo(Decision.ALLOW);
    }

    @Test
    void oneReportOnTopOfThePatternWarnsTheBanksThatAlreadyPaidOnce() {
        paidPlan();
        String rib = account();
        var banks = IntStream.range(0, 3).mapToObj(i -> bank()).toList();
        banks.forEach(b -> trust.assess(b, pay(rib, "customer")));
        var i = ma.fiq.common.text.Indicators.normalize(ma.fiq.common.text.Indicators.Type.RIB, rib, pepper).orElseThrow();
        var changed = new ma.fiq.common.events.Events.IndicatorChanged(UUID.randomUUID(), "RIB", i.value(), i.display());
        trust.reconsider(changed);
        assertThat(network.alerts(banks.getFirst().orgId(), true, 0).total()).as("nobody reported it yet").isZero();

        cache.evict("public:");
        knows(0.28, null);
        trust.reconsider(changed);
        trust.reconsider(changed);
        for (var b : banks) {
            var alerts = network.alerts(b.orgId(), true, 0).items();
            assertThat(alerts).singleElement().satisfies(a -> {
                assertThat(a.payments()).isEqualTo(1);
                assertThat(a.amountMad()).isEqualTo(500);
                assertThat(a.subject()).doesNotContain(rib);
            });
            assertThat(jdbc.sql("select count(*) from outbox where type = ? and payload->>'orgId' = ?").params(ma.fiq.common.events.Events.PAYMENTS_AT_RISK, b.orgId().toString()).query(Integer.class).single()).isEqualTo(1);
        }
        var alert = network.alerts(banks.getFirst().orgId(), true, 0).items().getFirst();
        fails(ErrorCode.NOT_FOUND, () -> network.handle(banks.getLast().orgId(), alert.id(), Outcome.RECALLED));
        assertThat(network.handle(banks.getFirst().orgId(), alert.id(), Outcome.RECALLED).handledAt()).isNotNull();
        fails(ErrorCode.INVALID_STATE, () -> network.handle(banks.getFirst().orgId(), alert.id(), Outcome.CONTACTED));
        assertThat(trust.assess(bank(), pay(rib, "customer")).decision()).isEqualTo(Decision.HOLD);
    }

    @Test
    void httpChecksKeyScopeAndFields() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("x", "x"));
        mvc.perform(post("/api/trust/v1/checks").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is4xxClientError());
        signIn();
        String usageOnly = key(Scope.USAGE).secret();
        mvc.perform(post("/api/trust/v1/transactions/assess").header("X-API-Key", usageOnly).contentType(MediaType.APPLICATION_JSON).content("{\"beneficiaryRib\":\"" + CLEAN + "\",\"amountMad\":10}"))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("MISSING_SCOPE"));
        signIn();
        String ok = key(Scope.TRANSACTIONS).secret();
        mvc.perform(post("/api/trust/v1/transactions/assess").header("X-API-Key", ok).contentType(MediaType.APPLICATION_JSON).content("{\"beneficiaryRib\":\"999780000000000000009903\",\"amountMad\":10}"))
            .andExpect(status().is(422)).andExpect(jsonPath("$.error.fieldErrors[0].field").value("beneficiaryRib"));
    }
}
