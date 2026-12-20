package ma.fiq.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import ma.fiq.common.text.Indicators.Type;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class IndicatorsTest {
    static final String PEPPER = "test-pepper";
    /** 22 digits + computed mod-97 key. */
    static final String RIB = rib("0117800000123456789012");

    public static String rib(String first22) {
        int key = 97 - new java.math.BigInteger(first22 + "00").mod(java.math.BigInteger.valueOf(97)).intValue();
        return first22 + String.format("%02d", key);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0612345678", "+212612345678", "00212 6 12 34 56 78", "06-12-34-56-78", "٠٦١٢٣٤٥٦٧٨", "+212 (0)612345678"})
    void phoneFormatsCollapseToOneValue(String raw) {
        assertThat(Indicators.normalize(Type.PHONE, raw, PEPPER)).hasValueSatisfying(i -> assertThat(i.value()).isEqualTo("+212612345678"));
    }

    @ParameterizedTest
    @CsvSource({
        "https://WWW.Amana-Colis.xyz/Pay/?utm_source=sms&id=4, amana-colis.xyz/Pay?id=4",
        "amana-colis[.]xyz/Pay, amana-colis.xyz/Pay",
        "http://user:pw@evil.top:8080/x#frag, evil.top/x"})
    void urlsAreCanonical(String raw, String expected) {
        assertThat(Indicators.normalize(Type.URL, raw, PEPPER)).hasValueSatisfying(i -> assertThat(i.value()).isEqualTo(expected));
    }

    @Test
    void ribIsCheckedHashedAndMasked() {
        var rib = Indicators.normalize(Type.RIB, RIB, PEPPER).orElseThrow();
        assertThat(rib.value()).hasSize(64).doesNotContain(RIB);
        assertThat(rib.display()).contains("••••").doesNotContain(RIB.substring(6, 20));
        String broken = RIB.substring(0, 23) + (RIB.charAt(23) == '9' ? '0' : (char) (RIB.charAt(23) + 1));
        assertThat(Indicators.normalize(Type.RIB, broken, PEPPER)).isEmpty();
    }

    @Test
    void extractsEverythingFromOneMessage() {
        var found = Indicators.extract("Colis bloqué: amana-colis.xyz/pay appelez 0612345678 RIB " + RIB + " ou mail a@b.com", PEPPER);
        assertThat(found).extracting(Indicators.Indicator::type).containsExactlyInAnyOrder(Type.URL, Type.DOMAIN, Type.RIB, Type.PHONE);
    }

    @Test
    void registrableDomainHandlesMoroccanSuffixes() {
        assertThat(Indicators.registrable("secure.login.bank.co.ma")).isEqualTo("bank.co.ma");
        assertThat(Indicators.registrable("a.b.example.com")).isEqualTo("example.com");
    }

    @Test
    void redactionRemovesCodesCardsAndEmails() {
        String out = Indicators.redact("Code 482913, carte 4111 1111 1111 1111, mail me@x.ma, montant 5000 DH");
        assertThat(out).doesNotContain("482913").doesNotContain("4111").doesNotContain("me@x.ma").contains("5000 DH");
    }

    @Test
    void disguisedContactsAreFound() {
        var found = Indicators.extract("Payez sur amana-colis[.]xyz ou gains (dot) top, ou O6 12 34 56 7O", "pepper").stream().map(Indicators.Indicator::value).toList();
        assertThat(found).contains("amana-colis.xyz", "gains.top", "+212612345670");
        assertThat(Indicators.extract("On arrive au point info. Top !", "pepper")).isEmpty();
    }
}
