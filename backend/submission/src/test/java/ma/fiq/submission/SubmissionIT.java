package ma.fiq.submission;



import static ma.fiq.common.TestData.bearer;
import static ma.fiq.common.TestData.person;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import ma.fiq.common.security.Actor;
import ma.fiq.common.security.InternalTokens;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.service.SubmissionService;
import ma.fiq.submission.service.analysis.DangerousLinks;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The other services are absent here, which also proves that analysis degrades instead of failing. */
@SpringBootTest(properties = {"fiq.outbox.delay=3600000", "spring.rabbitmq.listener.simple.auto-startup=false", "fiq.ai.follow-links=false",
    "fiq.services.account=http://127.0.0.1:1", "fiq.services.intelligence=http://127.0.0.1:1"})
@AutoConfigureMockMvc
class SubmissionIT {
    private static final String SCAM = "khoya sifti liya lcode li jak daba daroori";
    @Autowired SubmissionService submissions;
    @Autowired JdbcClient jdbc;
    @Autowired MockMvc mvc;
    @Autowired InternalTokens tokens;
    @MockitoBean DangerousLinks google;

    @Test
    void worksWithRulesAloneWhenEverythingElseIsDown() {
        UUID me = UUID.randomUUID();
        SubmissionView s = submissions.submit(me, "en", Kind.TEXT, SCAM, "k1");
        submissions.process(s.id());
        SubmissionView done = submissions.get(me, s.id());
        assertThat(done.status()).isEqualTo(Status.COMPLETED);
        assertThat(done.analysis().risk()).isEqualTo(Risk.HIGH);
        assertThat(done.analysis().mode()).isEqualTo("RULES");
        submissions.process(s.id()); // redelivery
        assertThat(jdbc.sql("select count(*) from outbox where type = 'submission.analyzed.v1' and payload->>'submissionId' = ?").param(s.id().toString()).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void aLinkListedByGoogleIsAReasonAndAnUnlistedOneIsNotAnExcuse() {
        when(google.threat(anyString())).thenReturn(Optional.empty());
        when(google.threat("listed-site.test/win")).thenReturn(Optional.of("SOCIAL_ENGINEERING"));
        UUID me = UUID.randomUUID();
        UUID listed = submissions.submit(me, "en", Kind.TEXT, "Regarde les photos du mariage https://listed-site.test/win", "g1").id();
        UUID unlisted = submissions.submit(me, "en", Kind.TEXT, "Regarde les photos du mariage https://other-site.test/win", "g2").id();
        submissions.process(listed);
        submissions.process(unlisted);
        Analysis a = submissions.get(me, listed).analysis();
        assertThat(a.risk()).isEqualTo(Risk.HIGH);
        assertThat(a.actions()).contains("DO_NOT_OPEN_LINK");
        assertThat(a.signals()).anyMatch(s -> s.code().equals("LISTED_BY_GOOGLE") && "Google Safe Browsing".equals(s.params().get("source")));
        assertThat(submissions.get(me, unlisted).analysis().risk()).isEqualTo(Risk.UNKNOWN);
    }

    @Test
    void aRepeatedKeyIsTheSameSubmissionEvenInParallel() throws Exception {
        UUID me = UUID.randomUUID();
        Callable<UUID> send = () -> submissions.submit(me, "en", Kind.TEXT, SCAM, "same").id();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var ids = new java.util.HashSet<UUID>();
            for (var f : IntStream.range(0, 8).mapToObj(i -> pool.submit(send)).toList()) ids.add(f.get());
            assertThat(ids).hasSize(1);
        }
    }

    @Test
    void ownersOnly() throws Exception {
        Actor a = person();
        Actor b = person();
        UUID id = submissions.submit(a.id(), "en", Kind.TEXT, SCAM, "k").id();
        mvc.perform(get("/api/v1/submissions/" + id).header("Authorization", bearer(tokens, a))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/submissions/" + id).header("Authorization", bearer(tokens, b))).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/submissions/" + id).header("Authorization", bearer(tokens, b))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/submissions/" + id)).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidInputNamesTheField() throws Exception {
        Actor a = person();
        for (var bad : List.of(List.of("text", "{\"content\":\" \"}"), List.of("phone", "{\"content\":\"123456789\"}"), List.of("rib", "{\"content\":\"999780000000000000009903\"}")))
            mvc.perform(post("/api/v1/submissions/" + bad.get(0)).header("Authorization", bearer(tokens, a)).header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content(bad.get(1)))
                .andExpect(status().is(422)).andExpect(jsonPath("$.error.fieldErrors[0].field").value("content"));
    }

    @Test
    void filesAreJudgedByTheirBytes() throws Exception {
        Actor a = person();
        var fake = new MockMultipartFile("file", "a.png", "image/png", "<svg onload=alert(1)>".getBytes());
        mvc.perform(multipart("/api/v1/submissions/media").file(fake).param("kind", "IMAGE").header("Authorization", bearer(tokens, a)).header("Idempotency-Key", "x1234567"))
            .andExpect(status().is4xxClientError());
        byte[] wav = new byte[4000];
        System.arraycopy("RIFF".getBytes(), 0, wav, 0, 4);
        System.arraycopy("WAVEfmt ".getBytes(), 0, wav, 8, 8);
        SubmissionView v = submissions.submitMedia(a.id(), "en", Kind.VOICE, wav, "voice");
        submissions.process(v.id());
        assertThat(submissions.get(a.id(), v.id()).status()).isEqualTo(Status.NEEDS_INPUT); // no speech provider is configured here
        assertThat(jdbc.sql("select count(*) from pending_media where submission_id = ?").param(v.id()).query(Integer.class).single()).isZero();
        submissions.complete(a.id(), v.id(), SCAM);
        submissions.process(v.id());
        assertThat(submissions.get(a.id(), v.id()).analysis().risk()).isEqualTo(Risk.HIGH);
    }

    @Test
    void theDailyLimitHolds() {
        UUID me = UUID.randomUUID();
        for (int i = 0; i < 20; i++) submissions.submit(me, "en", Kind.TEXT, SCAM + i, "n" + i);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> submissions.submit(me, "en", Kind.TEXT, SCAM, "one-more")).hasMessageContaining("QUOTA");
        // Deleting a check must not buy a new one, and the counter says so.
        submissions.delete(me, submissions.list(me, 0, 1, null).items().getFirst().id());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> submissions.submit(me, "en", Kind.TEXT, SCAM, "one-more")).hasMessageContaining("QUOTA");
        CheckUsage usage = submissions.usage(me);
        assertThat(usage.used()).isEqualTo(20);
        assertThat(usage.limit()).isEqualTo(20);
        assertThat(usage.nextAt()).isAfter(java.time.Instant.now());
    }

    @Test
    void parallelChecksCannotSlipPastTheLimit() throws Exception {
        UUID me = UUID.randomUUID();
        for (int i = 0; i < 18; i++) submissions.submit(me, "en", Kind.TEXT, SCAM + i, "n" + i);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(6)) {
            var all = new java.util.ArrayList<Callable<Boolean>>();
            for (int i = 0; i < 6; i++) {
                String key = "p" + i;
                all.add(() -> {
                    try {
                        submissions.submit(me, "en", Kind.TEXT, SCAM, key);
                        return true;
                    } catch (ma.fiq.common.error.ApiException e) {
                        return false;
                    }
                });
            }
            long accepted = 0;
            for (var f : pool.invokeAll(all)) if (f.get()) accepted++;
            assertThat(accepted).isEqualTo(2);
        }
    }
}
