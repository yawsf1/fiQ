package ma.fiq.submission.service.analysis;



import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import ma.fiq.common.text.Indicators;
import ma.fiq.submission.model.Dto.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PatternModelTest {
    private final PatternModel model = PatternModel.load();

    private static Analysis check(String text, RiskEngine.Intelligence intel) {
        return new RiskEngine().combine(Kind.TEXT, text, new RuleEngine().evaluate(text, Indicators.extract(text, "test")), intel, Optional.empty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Dépose 300 DH ce soir et tu retires 2700 DH mercredi, il reste deux places",
        "قرا ليا الأرقام اللي وصلوك فالتيليفون باش نحبسو العملية",
        "t9blti f lkhdma, khass ghir 300 dh dial visite médicale 9bel matsigni",
    })
    void recognisesAScamFromItsWording(String text) {
        assertThat(model.score(text)).isGreaterThan(RuleEngine.READS_LIKE_SCAM);
    }

    @ParameterizedTest
    @ValueSource(strings = {"On se retrouve samedi à 15h devant la gare ?", "ماما راني جاي، خلي ليا العشا", "ghda ntla9aw f l9ahwa m3a 18h"})
    void isSureAboutOrdinaryMessages(String text) {
        assertThat(model.score(text)).isLessThan(RuleEngine.READS_ORDINARY);
        assertThat(RiskEngine.settled(check(text, RiskEngine.Intelligence.NONE), text)).as("needs no second opinion").isTrue();
    }

    @Test
    void asksForASecondOpinionWhenItHesitates() {
        String text = "Je te rends les 400 DH par virement demain si tu me donnes ton RIB";
        assertThat(RiskEngine.settled(check(text, RiskEngine.Intelligence.NONE), text)).isFalse();
    }

    @Test
    void aKnownScamNamesItsFamilyAndCategory() {
        String text = "Votre colis est bloqué à la douane. Payez 45 DH avant ce soir";
        var near = new RiskEngine.Intelligence(List.of(), null, null, new KnownScam("parcel-fee", "DELIVERY", 0.9));
        Analysis a = check(text, near);
        assertThat(a.risk()).isEqualTo(Risk.HIGH);
        assertThat(a.category()).isEqualTo("DELIVERY");
        assertThat(a.signals()).anySatisfy(s -> {
            assertThat(s.code()).isEqualTo("KNOWN_SCAM");
            assertThat(s.params()).isEqualTo(Map.of("family", "parcel-fee"));
        });
        assertThat(a.risk()).as("the library is not a confirmed campaign").isNotEqualTo(Risk.CONFIRMED_CAMPAIGN);
    }

    @Test
    void aDistantLibraryEntryIsNoEvidence() {
        String text = "Le colis de ta sœur est chez le gardien";
        Analysis a = check(text, new RiskEngine.Intelligence(List.of(), null, null, new KnownScam("parcel-fee", "DELIVERY", 0.7)));
        assertThat(a.signals()).noneMatch(s -> s.code().equals("KNOWN_SCAM") || s.code().equals("RESEMBLES_SCAM"));
        assertThat(a.risk()).isEqualTo(Risk.LOW);
    }
}
