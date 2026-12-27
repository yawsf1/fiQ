package ma.fiq.submission.service.analysis;



import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The shipped model on messages it never learned from. Two strangers are linked when both messages get the same name. */
class ScamKindsTest {
    private record Named(String family, String said) {}

    @Test
    void linksTheSameScamInOtherWordsAndAlmostNothingElse() throws IOException {
        ScamKinds kinds = ScamKinds.load();
        List<Named> all = new ArrayList<>();
        for (String line : new String(getClass().getResourceAsStream("/reworded.txt").readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
            String[] p = line.split("\\|", 4);
            if (p[0].equals("TEST")) all.add(new Named(p[1], kinds.of(p[3]).map(ScamKinds.Guess::family).orElse(null)));
        }
        long right = all.stream().filter(n -> n.family.equals(n.said)).count();
        long wrong = all.stream().filter(n -> n.said != null && !n.said.equals(n.family)).count();
        int linked = 0;
        int mixed = 0;
        for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < all.size(); j++) {
            Named a = all.get(i);
            Named b = all.get(j);
            if (a.said == null || !a.said.equals(b.said)) continue;
            if (a.family.equals(b.family)) linked++;
            else mixed++;
        }
        System.out.printf("named %d of %d, wrongly %d; pairs linked %d of %d, mixed up %d%n", right, all.size(), wrong, linked, all.size() / 2, mixed);
        assertThat(right).isGreaterThanOrEqualTo(28);
        assertThat(wrong).isLessThanOrEqualTo(1);
        assertThat(mixed).isLessThanOrEqualTo(1);
    }
}
