package ma.fiq.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ScamLibraryTest {
    private final List<ScamLibrary.Entry> scams = ScamLibrary.scams(48);

    @Test
    void holdsThousandsOfMessagesInEveryLanguageOfTheCountry() {
        assertThat(scams).hasSizeGreaterThan(10_000);
        var perLanguage = scams.stream().collect(Collectors.groupingBy(ScamLibrary.Entry::language, Collectors.counting()));
        assertThat(perLanguage.get("fr")).isGreaterThan(2000);
        assertThat(perLanguage.get("ar")).isGreaterThan(1500);
        assertThat(perLanguage.get("dj")).isGreaterThan(1500);
        assertThat(perLanguage.get("az")).isGreaterThan(1500);
    }

    @Test
    void isTheSameEveryTimeAndFullyWritten() {
        assertThat(ScamLibrary.scams(48)).isEqualTo(scams);
        assertThat(scams).allSatisfy(e -> {
            assertThat(e.text()).doesNotContain("{", "}", "|", "(", ")");
            assertThat(Categories.valueOf(e.category())).isNotEqualTo(Categories.NONE);
        });
    }

    /** Nobody real may be named: only reserved domains and the number range used by the whole demonstration. */
    @Test
    void pointsToNobodyReal() {
        for (var e : scams) for (var i : Indicators.extract(e.text(), "test")) {
            if (i.type() == Indicators.Type.DOMAIN) assertThat(i.value()).as(e.text()).matches(".*(example|example\\.(com|net|org)|test)");
        }
        assertThat(scams).noneMatch(e -> e.text().matches(".*\\b0[67](?!000)\\d{8}\\b.*"));
    }
}
