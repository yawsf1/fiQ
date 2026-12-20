package ma.fiq.common.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Short-lived tokens exchanged only on the internal network. They never reach the browser. */
public class InternalTokens {
    private static final long TTL_SECONDS = 60;
    private final NimbusJwtEncoder encoder;
    private final SecretKey key;

    public InternalTokens(String secret) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("INTERNAL_JWT_SECRET must be at least 32 characters");
        }
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    public JwtDecoder decoder() {
        return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }

    public String forUser(UUID id, String email, String name, List<String> roles) {
        return sign(JwtClaimsSet.builder().subject(id.toString()).claim("email", email).claim("name", name).claim("roles", roles));
    }

    public String forService(String service) {
        return sign(JwtClaimsSet.builder().subject("service:" + service).claim("roles", List.of("SERVICE")));
    }

    private String sign(JwtClaimsSet.Builder claims) {
        Instant now = Instant.now();
        var set = claims.issuer("fiq-internal").issuedAt(now).expiresAt(now.plusSeconds(TTL_SECONDS)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), set)).getTokenValue();
    }
}
