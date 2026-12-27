package ma.fiq.gateway.security;



import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.registration.ClientRegistration;

class OidcSettingsTest {
    private static ClientRegistration registration(String id, String issuer) {
        return new GatewaySecurity().clients(id, "secret", issuer, "http://localhost:8088").findByRegistrationId("oidc");
    }

    @Test
    void the_return_address_is_the_public_one_including_its_port() {
        assertThat(registration("id", "").getRedirectUri()).isEqualTo("http://localhost:8088/api/v1/auth/oidc/callback");
    }

    @Test
    void no_client_means_no_external_sign_in() {
        assertThat(registration("", "")).isNull();
    }

    @Test
    void an_unusable_issuer_turns_it_off_without_failing() {
        assertThat(registration("id", "http://127.0.0.1:1/callback")).isNull();
    }
}
