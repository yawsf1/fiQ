package ma.fiq.submission.service.ai;



import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class AiOutputParserTest {
    private final AiOutputParser parser = new AiOutputParser(new JsonMapper());

    @Test
    void acceptsTheContractEvenInsideAMarkdownFence() {
        var o = parser.parse("```json\n{\"scam_probability\":0.9,\"category\":\"DELIVERY\",\"tactics\":[\"URGENCY\",\"URGENCY\",\"MADE_UP\"],\"explanation\":\"Fake parcel fee.\"}\n```", List.of()).orElseThrow();
        assertThat(o.score()).isEqualTo(0.9);
        assertThat(o.tactics()).containsExactly("URGENCY");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "I cannot help with that", "{", "[]",
        "{\"scam_probability\":\"0.9\",\"category\":\"DELIVERY\",\"explanation\":\"x\"}",
        "{\"scam_probability\":1.4,\"category\":\"DELIVERY\",\"explanation\":\"x\"}",
        "{\"scam_probability\":-0.1,\"category\":\"DELIVERY\",\"explanation\":\"x\"}",
        "{\"scam_probability\":0.5,\"category\":\"WHATEVER\",\"explanation\":\"x\"}",
        "{\"scam_probability\":0.5,\"category\":\"DELIVERY\"}",
        "{\"scam_probability\":0.5,\"category\":\"DELIVERY\",\"explanation\":\"https://evil.example\"}"})
    void refusesAnythingOutsideTheContract(String raw) {
        assertThat(parser.parse(raw, List.of())).isEmpty();
    }

    @Test
    void linksAndMarkupNeverReachTheReader() {
        var o = parser.parse("{\"scam_probability\":0.5,\"category\":\"OTHER\",\"explanation\":\"Go to https://evil.example/x <img src=1> now\"}", List.of()).orElseThrow();
        assertThat(o.explanation()).doesNotContain("evil").doesNotContain("<");
    }

    @Test
    void theModelOnlyPicksAmongTheNamesItWasGiven() {
        String raw = "{\"scam_probability\":0.9,\"category\":\"OTHER\",\"explanation\":\"x\",\"scam\":\"boss\"}";
        assertThat(parser.parse(raw, List.of("boss", "mule")).orElseThrow().scam()).isEqualTo("boss");
        assertThat(parser.parse(raw, List.of("mule")).orElseThrow().scam()).isNull();
    }

    @Test
    void anAnswerNamesATopicOrSaysSomething() {
        var topics = java.util.Set.of("PAID");
        assertThat(parser.answer("{\"topic\":\"PAID\",\"on_subject\":true,\"calls_it_safe\":false,\"answer\":\"\"}", topics).orElseThrow().topic()).isEqualTo("PAID");
        var said = parser.answer("{\"topic\":\"MADE_UP\",\"on_subject\":true,\"calls_it_safe\":false,\"answer\":\"See https://evil.example now <b>\"}", topics).orElseThrow();
        assertThat(said.topic()).isNull();
        assertThat(said.text()).doesNotContain("evil").doesNotContain("<");
        assertThat(parser.answer("{\"topic\":\"none\",\"on_subject\":true,\"calls_it_safe\":false,\"answer\":\"\"}", topics)).isEmpty();
        assertThat(parser.answer("{\"answer\":\"It is safe\"}", topics)).isEmpty();
    }
}
