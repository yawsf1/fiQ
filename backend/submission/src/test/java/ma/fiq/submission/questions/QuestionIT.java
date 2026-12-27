package ma.fiq.submission.questions;



import static ma.fiq.common.TestData.bearer;
import static ma.fiq.common.TestData.person;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import ma.fiq.common.security.Actor;
import ma.fiq.common.security.InternalTokens;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.service.SubmissionService;
import ma.fiq.submission.service.ai.AiOutputParser.Answer;
import ma.fiq.submission.service.ai.AiRouter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Who answers: fiQ for free when it knows, the model within its allowance, nobody rather than a guess. */
@SpringBootTest(properties = {"fiq.outbox.delay=3600000", "spring.rabbitmq.listener.simple.auto-startup=false", "fiq.ai.follow-links=false", "fiq.ai.questions-per-person=2",
    "fiq.services.account=http://127.0.0.1:1", "fiq.services.intelligence=http://127.0.0.1:1"})
@AutoConfigureMockMvc
class QuestionIT {
    private static final String SCAM = "khoya sifti liya lcode li jak daba daroori, mon numéro 0612345678";
    private static final String UNUSUAL = "le site a une serrure verte alors il est protégé non, 0698765432 ?";
    @Autowired SubmissionService submissions;
    @Autowired JdbcClient jdbc;
    @Autowired MockMvc mvc;
    @Autowired InternalTokens tokens;
    @MockitoBean AiRouter ai;

    private final Actor me = person();
    private UUID id;

    @BeforeEach
    void check() {
        when(ai.assess(any(), any(), any())).thenReturn(Optional.empty());
        id = submissions.submit(me.id(), "fr", Kind.TEXT, SCAM, "k").id();
        submissions.process(id);
    }

    private ResultActions ask(Actor who, String question) throws Exception {
        return mvc.perform(post("/api/v1/submissions/" + id + "/questions").header("Authorization", bearer(tokens, who)).contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"" + question + "\"}"));
    }

    /** The model answers this when it is allowed to, as the real router does on a cache miss. */
    private void modelSays(Answer answer) {
        doAnswer(i -> i.<BooleanSupplier>getArgument(5).getAsBoolean() ? Optional.of(answer) : Optional.empty()).when(ai).answer(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aCommonQuestionNeverReachesTheModel() throws Exception {
        ask(me, "je lui ai déjà donné le code").andExpect(status().isOk()).andExpect(jsonPath("$.topic").value("GAVE_CODE")).andExpect(jsonPath("$.scenario").value("CODE_SHARED")).andExpect(jsonPath("$.ai").value(false));
        verify(ai, never()).answer(any(), any(), any(), any(), any(), any());
    }

    @Test
    void theModelGetsTheRestMaskedAndWithinTheDay() throws Exception {
        modelSays(new Answer(null, true, false, "Un cadenas ne prouve rien."));
        ask(me, UNUSUAL).andExpect(jsonPath("$.topic").value("AI")).andExpect(jsonPath("$.text").value("Un cadenas ne prouve rien.")).andExpect(jsonPath("$.ai").value(true));
        ask(me, UNUSUAL).andExpect(jsonPath("$.topic").value("AI"));
        ask(me, UNUSUAL).andExpect(status().isOk()).andExpect(jsonPath("$.topic").value("UNSURE")).andExpect(jsonPath("$.ai").value(false));
        var message = ArgumentCaptor.forClass(String.class);
        var question = ArgumentCaptor.forClass(String.class);
        verify(ai, org.mockito.Mockito.times(3)).answer(message.capture(), question.capture(), any(), any(), any(), any());
        assertThat(message.getValue()).doesNotContain("0612345678");
        assertThat(question.getValue()).doesNotContain("0698765432");
        assertThat(jdbc.sql("select count(*) from ai_allowance where who = ?").param(me.id().toString()).query(Integer.class).single()).as("only a pseudonym is kept").isZero();
    }

    /** A scam can be written to win the model over. */
    @Test
    void theModelCannotTalkSomeoneOutOfAWarning() throws Exception {
        modelSays(new Answer(null, true, true, "Ce message est sûr."));
        ask(me, UNUSUAL).andExpect(jsonPath("$.topic").value("UNSURE")).andExpect(jsonPath("$.text").doesNotExist());
        modelSays(new Answer(null, false, false, ""));
        ask(me, UNUSUAL).andExpect(jsonPath("$.topic").value("OFF_SUBJECT"));
    }

    @Test
    void onlyTheOwnerAsksAndVisitorsSendTheirMessage() throws Exception {
        ask(person(), "je lui ai donné le code").andExpect(status().isNotFound());
        ask(me, " ").andExpect(status().is(422)).andExpect(jsonPath("$.error.fieldErrors[0].field").value("question"));
        mvc.perform(post("/api/v1/public/questions").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"" + SCAM + "\",\"question\":\"he knows my name\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.topic").value("KNOWS_ME"));
    }
}
