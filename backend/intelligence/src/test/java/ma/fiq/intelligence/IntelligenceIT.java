package ma.fiq.intelligence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import ma.fiq.common.TestData;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.events.Event;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Messaging;
import ma.fiq.common.security.Actor;
import ma.fiq.intelligence.model.Dto.*;
import ma.fiq.intelligence.repository.DemoHistory;
import ma.fiq.intelligence.service.CampaignService;
import ma.fiq.intelligence.service.KnownScams;
import ma.fiq.intelligence.service.ModerationService;
import ma.fiq.intelligence.service.RadarService;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {"fiq.outbox.delay=3600000"})
class IntelligenceIT {
    @Autowired CampaignService campaigns;
    @Autowired ModerationService moderation;
    @Autowired RadarService radar;
    @Autowired KnownScams library;
    @Autowired ma.fiq.common.cache.JsonCache cache;
    @Autowired RabbitTemplate rabbit;
    @Autowired JsonMapper json;
    @Autowired JdbcClient jdbc;
    private final Actor moderator = TestData.with(TestData.person(), "USER", "MODERATOR");

    private static String words(int n) {
        var r = new Random();
        var b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(r.ints(7, 'a', 'z' + 1).collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)).append(' ');
        return b.toString();
    }

    private static Events.SubmissionAnalyzed report(UUID user, String text, String site, boolean contribute, String risk) {
        var refs = site == null ? List.<Events.IndicatorRef>of() : List.of(new Events.IndicatorRef("DOMAIN", site, site.replace(".", "[.]")));
        return new Events.SubmissionAnalyzed(UUID.randomUUID(), user, "TEXT", Integer.toHexString(text.hashCode()) + text.length(), text, "FR", "PRIZE", risk, 0.9, "CASABLANCA_SETTAT", refs, contribute, Instant.now(), Instant.now(), null);
    }

    private UUID campaignOf(Events.SubmissionAnalyzed e) {
        return jdbc.sql("select campaign_id from report where id = ?").param(e.submissionId()).query((r, n) -> r.getObject(1, UUID.class)).optional().orElse(null);
    }

    private UUID candidate(String text, String site) {
        Events.SubmissionAnalyzed last = null;
        for (int i = 0; i < 3; i++) campaigns.ingest(last = report(UUID.randomUUID(), text, site, true, "HIGH"));
        return campaignOf(last);
    }

    @Test
    void onePersonIsNeverACampaign() {
        UUID insistent = UUID.randomUUID();
        Events.SubmissionAnalyzed last = null;
        for (int i = 0; i < 6; i++) campaigns.ingest(last = report(insistent, words(12) + i, "insistent-" + insistent.toString().substring(0, 6) + ".example", true, "HIGH"));
        assertThat(campaignOf(last)).isNull();
    }

    @Test
    void recognisesAKnownScamNobodyHasReportedYet() {
        library.load();
        library.load();
        assertThat(jdbc.sql("select count(*) from known_scam").query(Integer.class).single()).as("stored once").isGreaterThan(10_000)
            .isEqualTo(jdbc.sql("select count(distinct (family, language, text)) from known_scam").query(Integer.class).single());
        var known = campaigns.assess(new AssessRequest("Votre colis est bloqué à la douane. Payez 45 DH de frais avant ce soir", List.of(), null)).knownScam();
        assertThat(known.family()).isEqualTo("parcel-fee");
        assertThat(known.similarity()).isGreaterThan(0.78);
        assertThat(campaigns.assess(new AssessRequest("On se retrouve samedi devant la gare avec les enfants", List.of(), null)).knownScam()).isNull();
    }

    /** A new amount, other spellings, hidden letters and a fresh link each time: still one campaign. */
    @Test
    void changingTheMessageALittleEachTimeDoesNotHideTheCampaign() {
        String tail = words(6);
        UUID known = candidate("siftli 100dh daba f had site bach takhd 1000dh " + tail, null);
        for (String altered : List.of("sifet lia 150 dh daba f had site bach takhod 1500 dh ", "s i f t l i 1OOdh daba f had site bach t a k h d 1OOOdh ", "sıftlı 100dh dаbа f hаd site bach tаkhd 1000dh ")) {
            var copy = report(UUID.randomUUID(), altered + tail, "fresh-" + UUID.randomUUID().toString().substring(0, 8) + ".example", true, "HIGH");
            campaigns.ingest(copy);
            assertThat(campaignOf(copy)).as(altered).isEqualTo(known);
        }
    }

    private static Events.SubmissionAnalyzed told(String scam, String text) {
        return new Events.SubmissionAnalyzed(UUID.randomUUID(), UUID.randomUUID(), "TEXT", "told" + text.hashCode(), text, ma.fiq.common.text.TextNormalizer.detect(text).name(), "ACCOUNT_TAKEOVER", "HIGH", 0.9, "FES_MEKNES", List.of(), true, Instant.now(), Instant.now(), scam);
    }

    /** Three sentences in three languages with no word in common: one scam. */
    @Test
    void theSameScamInOtherWordsAndLanguagesIsOneCampaign() {
        String scam = "test-" + UUID.randomUUID();
        var darija = told(scam, "سمح ليا خويا حطيت نمرتك بلاصة ديالي قول ليا الأرقام اللي جاوك");
        var french = told(scam, "Je me suis trompé en créant mon profil, recopiez-moi les six chiffres reçus");
        var english = told(scam, "Hey I typed your phone by accident, could you pass me the digits");
        var other = told("other-" + UUID.randomUUID(), "Mouton Sardi livré chez vous, payez la moitié avant la fête");
        for (var e : List.of(darija, other, french)) campaigns.ingest(e);
        assertThat(campaignOf(french)).as("two people are not enough").isNull();
        campaigns.ingest(english);
        UUID id = campaignOf(english);
        assertThat(id).isNotNull().isEqualTo(campaignOf(darija)).isEqualTo(campaignOf(french));
        assertThat(campaignOf(other)).isNull();
        assertThat(jdbc.sql("select distinct linked_by from report where campaign_id = ? and id <> ?").params(id, english.submissionId()).query(String.class).list()).containsExactly("MEANING");
        CampaignDetail detail = radar.campaign(id, false);
        assertThat(detail.campaign().status()).isEqualTo(CampaignStatus.CANDIDATE);
        assertThat(detail.campaign().scam()).isEqualTo(scam);
        assertThat(detail.tellings()).extracting(Telling::language).containsExactlyInAnyOrder("DARIJA", "FRENCH", "ENGLISH");

        var next = new AssessRequest("3tini dak r9am li wslok rani ghlatt f nmra dyali", List.of(), scam);
        assertThat(campaigns.assess(next).campaign().otherWords()).isTrue();
        assertThat(campaigns.assess(new AssessRequest(next.text(), List.of(), null)).campaign()).as("without a sure name nothing is linked").isNull();
        // A copy of a report linked by meaning must not look surer than that report, until a human has read it.
        var copy = new AssessRequest(french.text(), List.of(), null);
        assertThat(campaigns.assess(copy).campaign().otherWords()).isTrue();
        moderation.decide(moderator, id, CampaignStatus.VERIFIED, "read all three");
        assertThat(campaigns.assess(copy).campaign().otherWords()).isFalse();
        assertThat(campaigns.assess(next).campaign().otherWords()).as("other words stay a lead").isTrue();
        jdbc.sql("update campaign set last_seen = now() - interval '20 days' where id = ?").param(id).update();
        assertThat(campaigns.assess(next).campaign()).as("weeks later it is another campaign").isNull();
    }

    @Test
    void threePeopleOpenACandidateThatOnlyAModeratorConfirms() {
        String text = words(14);
        String site = "c" + UUID.randomUUID().toString().substring(0, 8) + ".example";
        UUID id = candidate(text, site);
        assertThat(id).isNotNull();
        assertThat(jdbc.sql("select count(distinct payload->>'submissionId') from outbox where type = ? and payload->>'campaignId' = ?").params(Events.REPORT_LINKED, id.toString()).query(Integer.class).single())
            .as("everyone who reported it is linked, not only the last person").isEqualTo(3);
        var ask = new AssessRequest(text, List.of(new IndicatorRef("DOMAIN", site, site)), null);
        assertThat(campaigns.assess(ask).campaign().status()).isEqualTo(CampaignStatus.CANDIDATE);
        moderation.decide(moderator, id, CampaignStatus.VERIFIED, "checked");
        assertThat(campaigns.assess(ask).campaign().status()).isEqualTo(CampaignStatus.VERIFIED);
        assertThat(jdbc.sql("select note from history where target_id = ? and action = 'VERIFIED'").param(id).query(String.class).single()).isEqualTo("checked");
        moderation.decide(moderator, id, CampaignStatus.REJECTED, "was an advert");
        assertThat(campaigns.assess(ask).campaign()).isNull();
    }

    @Test
    void peopleWhoDoNotContributeAndHarmlessMessagesLeaveNoTrace() {
        var silent = report(UUID.randomUUID(), words(12), null, false, "HIGH");
        var harmless = report(UUID.randomUUID(), words(12), null, true, "LOW");
        campaigns.ingest(silent);
        campaigns.ingest(harmless);
        assertThat(jdbc.sql("select count(*) from report where id in (?, ?)").params(silent.submissionId(), harmless.submissionId()).query(Integer.class).single()).isZero();
    }

    @Test
    void reportersAreStoredUnderAPseudonym() {
        var e = report(UUID.randomUUID(), words(12), null, true, "HIGH");
        campaigns.ingest(e);
        assertThat(jdbc.sql("select reporter from report where id = ?").param(e.submissionId()).query(String.class).single()).doesNotContain(e.userId().toString());
        // userId must not survive anywhere in the shared schema's reports
        assertThat(jdbc.sql("select count(*) from report where reporter = ?").param(e.userId().toString()).query(Integer.class).single()).isZero();
    }

    @Test
    void theSameTextFromTheSamePersonCountsOnce() {
        UUID me = UUID.randomUUID();
        String text = words(12);
        campaigns.ingest(report(me, text, null, true, "HIGH"));
        campaigns.ingest(report(me, text, null, true, "HIGH"));
        assertThat(jdbc.sql("select count(*) from report where text = ?").param(text).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void anEventDeliveredTwiceIsAppliedOnceAndABrokenOneIsParked() throws Exception {
        var e = report(UUID.randomUUID(), words(12), null, true, "HIGH");
        var envelope = new Event(UUID.randomUUID(), Events.SUBMISSION_ANALYZED, Instant.now(), "test", null, json.valueToTree(e));
        for (int i = 0; i < 2; i++) rabbit.send(Messaging.EXCHANGE, Events.SUBMISSION_ANALYZED, message(json.writeValueAsBytes(envelope)));
        eventually(() -> campaignsCount(e.submissionId()) == 1);
        assertThat(jdbc.sql("select count(*) from processed_event where event_id = ?").param(envelope.id()).query(Integer.class).single()).isEqualTo(1);

        rabbit.send(Messaging.EXCHANGE, Events.SUBMISSION_ANALYZED, message("{broken".getBytes()));
        eventually(() -> {
            Message dead = rabbit.receive("intelligence.reports.dlq", 500);
            return dead != null && new String(dead.getBody()).equals("{broken");
        });
    }

    private int campaignsCount(UUID submission) {
        return jdbc.sql("select count(*) from report where id = ?").param(submission).query(Integer.class).single();
    }

    private static Message message(byte[] body) {
        return MessageBuilder.withBody(body).setContentType("application/json").setMessageId(UUID.randomUUID().toString()).build();
    }

    private static void eventually(java.util.function.BooleanSupplier done) throws InterruptedException {
        Instant end = Instant.now().plus(Duration.ofSeconds(40));
        while (!done.getAsBoolean()) {
            assertThat(Instant.now()).as("still waiting").isBefore(end);
            Thread.sleep(150);
        }
    }

    @Test
    void decisionsOnUnknownThingsFailCleanly() {
        assertThatThrownBy(() -> moderation.decide(moderator, UUID.randomUUID(), CampaignStatus.VERIFIED, "x")).isInstanceOf(ApiException.class);
    }

    /** Three years of demonstration data, rolled back afterwards. */
    @Test
    @org.springframework.transaction.annotation.Transactional
    void theSimulatedHistoryHoldsTogether() {
        int written = new DemoHistory(jdbc).write("test", "pepper");
        assertThat(written).isGreaterThan(50_000);
        cache.evict("public:");
        for (int days : new int[] {30, 365, 1095}) {
            var r = radar.radar(days, null, Source.ALL);
            assertThat(r.timeline().stream().mapToInt(DayCount::reports).sum()).as("the chart adds up to the total over %d days", days).isEqualTo(r.reports());
            assertThat(r.categories().stream().mapToInt(CategoryCount::reports).sum()).isEqualTo(r.reports());
            assertThat(r.timeline().size()).isLessThanOrEqualTo(days == 1095 ? 38 : days == 365 ? 54 : 30);
        }
        assertThat(jdbc.sql("select count(*) from campaign c where demo and report_count <> (select count(*) from report r where r.campaign_id = c.id)").query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from report where created_at > now()").query(Integer.class).single()).isZero();
    }
}
