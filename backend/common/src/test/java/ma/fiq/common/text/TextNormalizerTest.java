package ma.fiq.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import ma.fiq.common.text.TextNormalizer.Language;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class TextNormalizerTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "عافاك صيفط ليا الكود اللي وصلك دابا|DARIJA",
        "salam khoya 3afak sift lia lcode li wslek daba|ARABIZI",
        "Votre colis est en attente, veuillez payer les frais|FRENCH",
        "تم إيقاف حسابكم البنكي يرجى التواصل معنا|ARABIC",
        "Your account has been suspended, click here|ENGLISH",
        "12345|UNKNOWN"})
    void detectsLanguage(String text, Language expected) {
        assertThat(TextNormalizer.detect(text)).isEqualTo(expected);
    }

    @Test
    void skeletonBridgesScripts() {
        assertThat(TextNormalizer.skeleton("صيفط")).isEqualTo(TextNormalizer.skeleton("sift"));
        assertThat(TextNormalizer.skeleton("فلوس")).isEqualTo(TextNormalizer.skeleton("flous"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "s i f t l i 100dh|siftli 100dh",
        "s-i-f-t-l-i lcode|siftli lcode",
        "s.i.f.t.l.i lcode|siftli lcode",
        "s i f t  l i y a  l c o d e|sift liya lcode",
        "s🔥i🔥f🔥t lcode|sift lcode",
        "ص ي ف ط الكود|صيفط الكود",
        "si*ft*li l_code|siftli lcode",
        "sıftlı hаd lсоdе|siftli had lcode",
        "ꜱɪꜰᴛʟɪ ʟᴄᴏᴅᴇ|siftli lcode",
        "𝐬𝐢𝐟𝐭𝐥𝐢 ⓛⓒⓞⓓⓔ|siftli lcode",
        "1OOdh o takhd 1OOO dh|100dh o takhd 1000 dh",
        "l00 dh f l1yom|100 dh f liyom",
        "1 0 0 0 dh|1000 dh",
        "c0de p@yer|code payer",
        "siiiiftli daaaaba|siftli daba"})
    void disguisedSpellingsAreUndone(String hidden, String plain) {
        assertThat(TextNormalizer.normalize(hidden)).isEqualTo(plain);
    }

    /** Arabizi writes sounds with digits, and people write abbreviations, addresses and lists. None of that is a trick. */
    @ParameterizedTest
    @ValueSource(strings = {"il n y a pas de bus", "9oli liya wach 3la 7sabek", "nta o ana f 2 w 3 dh", "ecris a compte@poste.ma ou www.poste.ma/a0b", "rdv a 10 h 30, salle 2 b", "привет, как твои дела", "code 482913", "chno 3ndek", "attends... ok"})
    void ordinaryWritingIsLeftAlone(String text) {
        assertThat(TextNormalizer.normalize(text)).isEqualTo(java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKD).replaceAll("\\p{M}", ""));
        assertThat(TextNormalizer.disguised(text)).isEmpty();
    }

    @Test
    void abbreviationsAreReadButNotSuspicious() {
        assertThat(TextNormalizer.normalize("Votre R.I.B de la C.N.S.S")).isEqualTo("votre rib de la cnss");
        assertThat(TextNormalizer.disguised("Votre R.I.B de la C.N.S.S")).isEmpty();
    }

    @Test
    void zeroWidthCharactersCannotHideWords() {
        assertThat(TextNormalizer.normalize("co\u200Bde P\u200DIN")).isEqualTo("code pin");
    }
}
