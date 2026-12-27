package ma.fiq.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;

import java.util.UUID;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.identity.model.Dto;
import ma.fiq.identity.repository.UserRepository;
import ma.fiq.identity.service.IdentityService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@SpringBootTest(properties = {"fiq.outbox.delay=3600000"})
class IdentityIT {
    private static final String PASSWORD = "olive mint samovar 42";
    @Autowired IdentityService identity;
    @Autowired UserRepository users;
    @Autowired JdbcClient jdbc;
    @MockitoSpyBean StringRedisTemplate redis;

    private static String address() {
        return "it-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
    }

    private static void fails(ErrorCode code, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code).isEqualTo(code));
    }

    private static Dto.InternalLogin credentials(String email, String password) {
        return new Dto.InternalLogin(email, password, "10.0.0.1", "test");
    }

    /** Reads the link out of the mail event, the only place the plain token exists. */
    private String token(String email, String template) {
        String link = jdbc.sql("select payload->>'link' from outbox where payload->>'email' = ? and payload->>'template' = ? order by seq desc limit 1").params(email, template).query(String.class).single();
        return link.substring(link.indexOf("token=") + 6);
    }

    private String registered() {
        String email = address();
        identity.register(new Dto.RegisterRequest("Someone", email, PASSWORD, "en"));
        return email;
    }

    private String verified() {
        String email = registered();
        identity.verifyEmail(token(email, "verify-email"));
        return email;
    }

    @Test
    void anUnconfirmedAddressCannotSignInAndALinkWorksOnce() {
        String email = registered();
        fails(ErrorCode.EMAIL_NOT_VERIFIED, () -> identity.login(credentials(email, PASSWORD)));
        String token = token(email, "verify-email");
        assertThat(jdbc.sql("select count(*) from one_time_token where hash = ?").param(token).query(Integer.class).single()).isZero();
        identity.verifyEmail(token);
        assertThatThrownBy(() -> identity.verifyEmail(token)).isInstanceOf(ApiException.class);
        assertThat(identity.login(credentials(email.toUpperCase(), PASSWORD)).email()).isEqualTo(email);
    }

    @Test
    void passwordsAreHashed() {
        String email = registered();
        String hash = users.findByEmail(email).orElseThrow().getPasswordHash();
        assertThat(hash).doesNotContain(PASSWORD).startsWith("$");
    }

    @Test
    void registeringTwiceDoesNotRevealTheAccountNorReplaceIt() {
        String email = verified();
        identity.register(new Dto.RegisterRequest("Intruder", email, "a different phrase 9", "en"));
        assertThat(identity.login(credentials(email, PASSWORD)).name()).isEqualTo("Someone");
    }

    @Test
    void guessingLocksTheAccountForAWhile() {
        String email = verified();
        for (int i = 0; i < 20; i++) {
            try {
                identity.login(credentials(email, "wrong"));
            } catch (ApiException e) {
                if (e.code == ErrorCode.ACCOUNT_LOCKED) break;
            }
        }
        fails(ErrorCode.ACCOUNT_LOCKED, () -> identity.login(credentials(email, PASSWORD)));
        jdbc.sql("update users set locked_until = now() - interval '1 second' where email = ?").param(email).update();
        assertThat(identity.login(credentials(email, PASSWORD)).email()).isEqualTo(email);
    }

    /** Old sessions end through Redis. If that fails, the password must not change either, and the link must keep working. */
    @Test
    void aResetThatCannotEndOldSessionsChangesNothing() {
        String email = verified();
        identity.forgot(email);
        String token = token(email, "reset-password");
        doThrow(new RedisConnectionFailureException("down")).doCallRealMethod().when(redis).opsForValue();
        Dto.ResetPasswordRequest request = new Dto.ResetPasswordRequest(token, "another good phrase 7");
        assertThatThrownBy(() -> identity.reset(request)).isInstanceOf(RedisConnectionFailureException.class);
        assertThat(identity.login(credentials(email, PASSWORD)).email()).isEqualTo(email);
        identity.reset(request);
        assertThat(identity.login(credentials(email, "another good phrase 7")).email()).isEqualTo(email);
    }

    @Test
    void resettingChangesThePasswordOnce() {
        String email = verified();
        identity.forgot(email);
        String token = token(email, "reset-password");
        identity.reset(new Dto.ResetPasswordRequest(token, "another good phrase 7"));
        fails(ErrorCode.INVALID_CREDENTIALS, () -> identity.login(credentials(email, PASSWORD)));
        identity.login(credentials(email, "another good phrase 7"));
        assertThatThrownBy(() -> identity.reset(new Dto.ResetPasswordRequest(token, "yet another phrase 8"))).isInstanceOf(ApiException.class);
        identity.forgot(address()); // unknown addresses get the same silent answer
    }

    @ParameterizedTest
    @ValueSource(strings = {"aaaaaaaaaaaa", "password123", "azerty123456"})
    void weakPasswordsAreRefused(String weak) {
        fails(ErrorCode.VALIDATION_ERROR, () -> identity.register(new Dto.RegisterRequest("Someone", address(), weak, "en")));
    }

    @Test
    void aShortAddressDoesNotMakeEveryPasswordWeak() {
        identity.register(new Dto.RegisterRequest("Short", "a@" + UUID.randomUUID().toString().substring(0, 8) + ".test", PASSWORD, "en"));
    }

    @Test
    void anUnverifiedPreRegistrationCannotHijackASingleSignOn() {
        String email = registered();
        identity.oauth(new Dto.InternalOAuth("oidc", UUID.randomUUID().toString(), email, "Real Owner", true, null, null));
        fails(ErrorCode.INVALID_CREDENTIALS, () -> identity.login(credentials(email, PASSWORD)));
        fails(ErrorCode.EMAIL_NOT_VERIFIED, () -> identity.oauth(new Dto.InternalOAuth("oidc", UUID.randomUUID().toString(), address(), "X", false, null, null)));
    }

    @Test
    void everyGuestGetsAnEmptyAccountNobodyElseCanEnter() {
        var one = identity.guest(new Dto.InternalGuest("ary", "10.0.0.1", "test"));
        var two = identity.guest(new Dto.InternalGuest("fr", "10.0.0.1", "test"));
        assertThat(one.id()).isNotEqualTo(two.id());
        assertThat(one.roles()).containsExactly("USER");
        assertThat(two.name()).startsWith("Visiteur ");
        fails(ErrorCode.INVALID_CREDENTIALS, () -> identity.login(credentials(one.email(), PASSWORD)));
    }

    @Test
    void suspendedPeopleCannotSignInAndAdministratorsCannotBeSuspended() {
        String email = verified();
        UUID id = users.findByEmail(email).orElseThrow().getId();
        identity.setStatus(UUID.randomUUID(), id, "SUSPENDED");
        fails(ErrorCode.ACCOUNT_SUSPENDED, () -> identity.login(credentials(email, PASSWORD)));
        jdbc.sql("update users set role = 'ADMIN' where id = ?").param(id).update();
        fails(ErrorCode.INVALID_STATE, () -> identity.setStatus(UUID.randomUUID(), id, "ACTIVE"));
    }
}
