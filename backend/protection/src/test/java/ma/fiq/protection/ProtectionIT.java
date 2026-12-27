package ma.fiq.protection;



import static ma.fiq.common.TestData.bearer;
import static ma.fiq.common.TestData.person;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import ma.fiq.common.security.Actor;
import ma.fiq.common.security.InternalTokens;
import ma.fiq.protection.model.Dto.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {"fiq.outbox.delay=3600000", "spring.rabbitmq.listener.simple.auto-startup=false"})
@AutoConfigureMockMvc
class ProtectionIT {
    @Autowired MockMvc mvc;
    @Autowired InternalTokens tokens;
    @Autowired JsonMapper json;
    private final Actor me = person();

    private MockHttpServletRequestBuilder as(Actor a, MockHttpServletRequestBuilder r, String body) {
        return r.header("Authorization", bearer(tokens, a)).header("Accept-Language", "en").contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String incident() throws Exception {
        return json.readTree(mvc.perform(as(me, post("/api/v1/incidents"), "{\"scenario\":\"MONEY_SENT\",\"amountMad\":1500}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").stringValue();
    }

    @ParameterizedTest
    @EnumSource(Scenario.class)
    void everySituationHasAPlanInEveryLanguage(Scenario s) throws Exception {
        for (String language : List.of("en", "fr", "ar", "ary"))
            mvc.perform(get("/api/v1/public/first-aid/" + s).header("Accept-Language", language)).andExpect(status().isOk())
                .andExpect(jsonPath("$.steps.length()").value(s.steps.size())).andExpect(content().string(not(containsString("aid."))));
    }

    @Test
    void theSummaryIsPrivateAndCannotCarryMarkup() throws Exception {
        String id = incident();
        mvc.perform(as(me, post("/api/v1/incidents/" + id + "/evidence"), "{\"type\":\"MESSAGE\",\"detail\":\"<script>alert(1)</script>\"}")).andExpect(status().is2xxSuccessful());
        String html = mvc.perform(get("/api/v1/incidents/" + id + "/summary").header("Authorization", bearer(tokens, me))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("&lt;script&gt;").doesNotContain("<script>alert");
        mvc.perform(get("/api/v1/incidents/" + id + "/summary").header("Authorization", bearer(tokens, person()))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/incidents/" + id)).andExpect(status().isUnauthorized());
    }

    @Test
    void stepsAreRememberedAndUnknownOnesRefused() throws Exception {
        String id = incident();
        mvc.perform(as(me, put("/api/v1/incidents/" + id + "/steps/KEEP_PROOF"), "{\"done\":true}")).andExpect(status().isOk());
        mvc.perform(as(me, get("/api/v1/incidents/" + id), "")).andExpect(jsonPath("$.steps[?(@.code=='KEEP_PROOF')].done").value(true));
        mvc.perform(as(me, put("/api/v1/incidents/" + id + "/steps/NOT_A_STEP"), "{\"done\":true}")).andExpect(status().is4xxClientError());
    }
}
