package ma.fiq.gateway.model;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import ma.fiq.common.Limits;
import ma.fiq.gateway.SessionUser;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

public final class Dto {
    private Dto() {}

    public record LoginRequest(@NotBlank @Email @Size(max = Limits.EMAIL_MAX) String email, @NotBlank @Size(max = Limits.PASSWORD_MAX) String password) {}

    public record InternalLogin(String email, String password, String ip, String agent) {}

    /** Everything the shell needs in one round trip. Optional parts are null when their service is down. */
    public record Me(SessionUser user, JsonNode account, Integer unread) {}

    /** Which button the sign-in page shows; null when no external provider is configured. */
    public enum External { GOOGLE, OTHER }

    /**
     * @param guests whether people may look around without registering
     * @param link   the public address other phones can open; null when this copy is only reachable from its own computer
     */
    public record Bootstrap(Me me, External oidc, boolean demo, boolean guests, String link) {}

    public record GuestRequest(@NotNull @Pattern(regexp = "en|fr|ar|ary") String language) {}

    public record InternalGuest(String language, String ip, String agent) {}

    public record ServiceHealth(String service, String status, long latencyMs) {}
}
