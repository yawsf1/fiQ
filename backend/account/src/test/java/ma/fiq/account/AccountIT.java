package ma.fiq.account;

import static ma.fiq.common.TestData.bearer;
import static ma.fiq.common.TestData.person;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import ma.fiq.account.model.Dto.*;
import ma.fiq.account.service.AccountService;
import ma.fiq.account.service.BillingService;
import ma.fiq.account.service.FamilyService;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.security.Actor;
import ma.fiq.common.security.InternalTokens;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"fiq.outbox.delay=3600000", "spring.rabbitmq.listener.simple.auto-startup=false"})
@AutoConfigureMockMvc
class AccountIT {
    @Autowired AccountService accounts;
    @Autowired FamilyService families;
    @Autowired BillingService billing;
    @Autowired JdbcClient jdbc;
    @Autowired MockMvc mvc;
    @Autowired InternalTokens tokens;

    private Actor someone() {
        Actor a = person();
        accounts.createProfile(a.id(), a.email(), a.name(), "en");
        return a;
    }

    private static void fails(ErrorCode code, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code).isEqualTo(code));
    }

    /** Runs the same action from several threads at the same instant and counts the ones that worked. */
    private static int race(int threads, Callable<?> action) throws Exception {
        var gate = new CyclicBarrier(threads);
        var won = new AtomicInteger();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var f : IntStream.range(0, threads).mapToObj(i -> pool.submit(() -> {
                gate.await();
                try {
                    action.call();
                    won.incrementAndGet();
                } catch (ApiException ignored) {
                    // losing is a valid outcome
                }
                return null;
            })).toList()) f.get();
        }
        return won.get();
    }

    // payments

    private PaymentView buy(Actor a, PlanCode plan) {
        return billing.checkout(a, OwnerType.USER, a.id(), new CheckoutRequest(plan, null, "key-" + UUID.randomUUID()));
    }

    private int events(String type, UUID subject) {
        return jdbc.sql("select count(*) from outbox where type = ? and payload::text like ?").params(type, "%" + subject + "%").query(Integer.class).single();
    }

    @Test
    void onlySettlementGrantsThePlan() {
        Actor a = someone();
        PaymentView p = buy(a, PlanCode.FAMILY);
        assertThat(p.status()).isEqualTo("PENDING");
        assertThat(billing.confirm(p.id(), DemoMethod.APPROVED).status()).isEqualTo("PROCESSING");
        assertThat(billing.entitlements(OwnerType.USER, a.id()).plan()).isEqualTo("FREE");
        billing.settle(p.id());
        assertThat(billing.entitlements(OwnerType.USER, a.id()).plan()).isEqualTo("FAMILY");
        assertThat(billing.billing(OwnerType.USER, a.id()).payments().getFirst().invoiceNumber()).startsWith("DEMO-");
    }

    @Test
    void doubleClicksAndDuplicateDeliveriesPayOnce() throws Exception {
        Actor a = someone();
        var request = new CheckoutRequest(PlanCode.FAMILY, null, "same-key-" + a.id());
        race(6, () -> billing.checkout(a, OwnerType.USER, a.id(), request));
        List<PaymentView> all = billing.billing(OwnerType.USER, a.id()).payments();
        assertThat(all).hasSize(1);
        UUID id = all.getFirst().id();
        race(6, () -> billing.confirm(id, DemoMethod.APPROVED));
        assertThat(events(Events.PAYMENT_PROCESSING, id)).isEqualTo(1);
        race(6, () -> {
            billing.settle(id);
            return null;
        });
        assertThat(events(Events.ENTITLEMENTS_CHANGED, a.id())).isEqualTo(1);
        assertThat(jdbc.sql("select count(*) from subscription where owner_id = ?").param(a.id()).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void aRefusedPaymentChangesNothing() {
        Actor a = someone();
        PaymentView p = buy(a, PlanCode.FAMILY);
        billing.confirm(p.id(), DemoMethod.DECLINED);
        billing.settle(p.id());
        billing.confirm(p.id(), DemoMethod.APPROVED); // too late: the first answer stands
        billing.settle(p.id());
        assertThat(billing.billing(OwnerType.USER, a.id()).payments().getFirst().status()).isEqualTo("FAILED");
        assertThat(billing.entitlements(OwnerType.USER, a.id()).plan()).isEqualTo("FREE");
    }

    @Test
    void cancellingKeepsThePaidPeriodAndRefundEndsIt() {
        Actor a = someone();
        PaymentView p = buy(a, PlanCode.FAMILY);
        billing.confirm(p.id(), DemoMethod.APPROVED);
        billing.settle(p.id());
        billing.cancel(OwnerType.USER, a.id());
        assertThat(billing.entitlements(OwnerType.USER, a.id()).plan()).isEqualTo("FAMILY");
        billing.resume(OwnerType.USER, a.id());
        billing.refund(p.id());
        assertThat(billing.entitlements(OwnerType.USER, a.id()).plan()).isEqualTo("FREE");
        fails(ErrorCode.INVALID_STATE, () -> billing.refund(p.id()));
    }

    @Test
    void renewalChargesOnceAndACancelledPlanEnds() {
        Actor a = someone();
        PaymentView p = buy(a, PlanCode.FAMILY);
        billing.confirm(p.id(), DemoMethod.APPROVED);
        billing.settle(p.id());
        billing.simulateRenewal(OwnerType.USER, a.id());
        billing.simulateRenewal(OwnerType.USER, a.id()); // same period, same key
        assertThat(billing.billing(OwnerType.USER, a.id()).payments()).filteredOn(x -> x.reason().equals("RENEWAL")).hasSize(1);
        billing.cancel(OwnerType.USER, a.id());
        billing.simulateRenewal(OwnerType.USER, a.id());
        assertThat(billing.entitlements(OwnerType.USER, a.id()).plan()).isEqualTo("FREE");
    }

    @Test
    void refundsCloseAfterFourteenDays() {
        Actor a = someone();
        PaymentView p = buy(a, PlanCode.FAMILY);
        billing.confirm(p.id(), DemoMethod.APPROVED);
        billing.settle(p.id());
        jdbc.sql("update payment set settled_at = now() - interval '15 days' where id = ?").param(p.id()).update();
        fails(ErrorCode.INVALID_STATE, () -> billing.refund(p.id()));
    }

    // family

    private void join(Actor owner, Actor guest) {
        families.invite(owner, new FamilyInviteRequest(guest.email()));
        accounts.answer(guest, accounts.pendingFor(guest).getFirst().id(), true);
    }

    private static Events.SubmissionAnalyzed risky(Actor a, Instant received) {
        return new Events.SubmissionAnalyzed(UUID.randomUUID(), a.id(), "TEXT", "h", "the message", "FR", "RELATIVE", "HIGH", 0.9, null, List.of(), true, Instant.now(), received, null);
    }

    @Test
    void sharingStartsAtNothingAndNeverReachesBack() {
        Actor owner = someone();
        Actor parent = someone();
        families.create(owner, new FamilyRequest("Home"));
        join(owner, parent);
        Instant before = Instant.now();
        families.onAnalyzed(risky(parent, before));
        assertThat(families.view(owner).alerts()).isEmpty();

        families.consent(parent, new ConsentRequest(ShareLevel.SUMMARY, true));
        families.onAnalyzed(risky(parent, before)); // received before consent, analysed after
        assertThat(families.view(owner).alerts()).isEmpty();

        families.onAnalyzed(risky(parent, Instant.now().plusMillis(5)));
        assertThat(families.view(owner).alerts()).singleElement().satisfies(x -> assertThat(x.message()).isNull());

        families.consent(parent, new ConsentRequest(ShareLevel.FULL, true));
        families.onAnalyzed(risky(parent, Instant.now().plusMillis(5)));
        assertThat(families.view(owner).alerts()).anySatisfy(x -> assertThat(x.message()).isEqualTo("the message"));

        families.consent(parent, new ConsentRequest(ShareLevel.NONE, true)); // withdrawing hides texts already shared automatically
        assertThat(families.view(owner).alerts()).allSatisfy(x -> assertThat(x.message()).isNull());
    }

    @Test
    void invitationsBelongToTheInvitedAddressAndSeatsAreLimited() {
        Actor owner = someone();
        Actor guest = someone();
        Actor stranger = someone();
        families.create(owner, new FamilyRequest("Home"));
        families.invite(owner, new FamilyInviteRequest(guest.email()));
        UUID id = accounts.pendingFor(guest).getFirst().id();
        fails(ErrorCode.INVALID_TOKEN, () -> accounts.answer(stranger, id, true));
        accounts.answer(guest, id, true);
        fails(ErrorCode.PLAN_LIMIT, () -> families.invite(owner, new FamilyInviteRequest(stranger.email()))); // the free plan has two places
    }

    // organizations

    private UUID organization(Actor owner) {
        return accounts.createOrganization(owner, new OrgRequest("Org", Sector.BANK)).id();
    }

    private void hire(Actor owner, UUID org, Actor who, OrgRole role) {
        accounts.inviteToOrganization(owner, org, new OrgInviteRequest(who.email(), role));
        accounts.answer(who, accounts.pendingFor(who).getFirst().id(), true);
    }

    @Test
    void rolesAreEnforcedByTheServer() throws Exception {
        Actor owner = someone();
        Actor admin = someone();
        Actor viewer = someone();
        UUID org = organization(owner);
        hire(owner, org, admin, OrgRole.ADMIN);
        hire(owner, org, viewer, OrgRole.VIEWER);
        fails(ErrorCode.ACCESS_DENIED, () -> accounts.changeRole(viewer, org, viewer.id(), OrgRole.OWNER));
        fails(ErrorCode.ACCESS_DENIED, () -> accounts.changeRole(admin, org, admin.id(), OrgRole.OWNER));
        fails(ErrorCode.ACCESS_DENIED, () -> accounts.removeMember(admin, org, owner.id()));
        fails(ErrorCode.NOT_FOUND, () -> accounts.members(someone(), org));
        fails(ErrorCode.LAST_OWNER, () -> accounts.removeMember(owner, org, owner.id()));
        assertThat(accounts.audit(owner, org)).extracting(AuditView::action).contains("ORG_CREATED", "MEMBER_INVITED", "MEMBER_JOINED");

        mvc.perform(post("/api/v1/billing/checkout").header("Authorization", bearer(tokens, admin)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"plan\":\"STARTER\",\"orgId\":\"" + org + "\",\"idempotencyKey\":\"12345678\"}")).andExpect(status().isForbidden());
    }

    @Test
    void twoOwnersLeavingTogetherLeaveOneBehind() throws Exception {
        Actor one = someone();
        Actor two = someone();
        UUID org = organization(one);
        hire(one, org, two, OrgRole.OWNER);
        var next = new AtomicInteger();
        int left = race(2, () -> {
            Actor me = next.getAndIncrement() == 0 ? one : two;
            accounts.removeMember(me, org, me.id());
            return null;
        });
        assertThat(left).isEqualTo(1);
    }

    // http contract

    @Test
    void errorsShareOneLocalisedEnvelope() throws Exception {
        Actor a = someone();
        mvc.perform(post("/api/v1/orgs").header("Authorization", bearer(tokens, a)).header("Accept-Language", "fr").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\",\"sector\":\"BANK\"}"))
            .andExpect(status().is(422)).andExpect(jsonPath("$.success").value(false)).andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.error.fieldErrors[0].field").value("name")).andExpect(jsonPath("$.error.traceId").isNotEmpty());
        mvc.perform(get("/api/v1/family")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/internal/users/" + a.id() + "/entitlements").header("Authorization", bearer(tokens, a))).andExpect(status().isForbidden());
    }
}
