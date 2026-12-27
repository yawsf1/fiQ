package ma.fiq.submission.service.questions;



import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Questions written before the examples in questions.txt. A wrong answer is worse than none, so it is counted apart. */
class TopicsTest {
    private record Asked(String set, String topic, String language, String text) {}

    private final Topics topics = new Topics();

    private static List<Asked> asked(String set) throws IOException {
        return new String(TopicsTest.class.getResourceAsStream("/questions.txt").readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> l.startsWith(set)).map(l -> l.split("\\|", 4)).map(p -> new Asked(p[0], p[1], p[2], p[3])).toList();
    }

    @Test
    void answersMostQuestionsItselfAndRarelyAnotherOne() throws IOException {
        for (String set : List.of("DEV", "TEST")) {
            int right = 0;
            int wrong = 0;
            int known = 0;
            for (Asked a : asked(set)) {
                var g = topics.closest(a.text);
                String said = topics.of(a.text).orElse("NONE");
                if (!a.topic.equals("NONE")) known++;
                if (said.equals(a.topic) && !said.equals("NONE")) right++;
                else if (!said.equals("NONE")) wrong++;
                if (set.equals("DEV") && !said.equals(a.topic)) System.out.printf("%s said %s, closest %s %.2f +%.2f: %s%n", a.topic, said, g.topic(), g.similarity(), g.margin(), a.text);
            }
            System.out.printf("%s: right %d of %d, wrong %d%n", set, right, known, wrong);
            assertThat(right).as(set).isGreaterThanOrEqualTo((int) (known * 0.6));
            assertThat(wrong).as(set).isLessThanOrEqualTo(3);
        }
    }
}
