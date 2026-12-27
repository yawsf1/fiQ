package ma.fiq.submission.service.analysis;



import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TranscriptTest {
    @ParameterizedTest
    @ValueSource(strings = {"", " .", " Thank you.", "Merci.", "شكرا", "اشتركوا في القناة", "Sous-titres réalisés par la communauté d'Amara.org"})
    void silenceIsNotATranscript(String invented) {
        assertThat(MediaReader.audible(invented)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Mama ana bedelt numero, sifti liya 1500 dh", "عافاك صيفط ليا الكود دابا", "Envoie-moi le code maintenant"})
    void spokenRequestsAre(String said) {
        assertThat(MediaReader.audible(said)).isTrue();
    }
}
