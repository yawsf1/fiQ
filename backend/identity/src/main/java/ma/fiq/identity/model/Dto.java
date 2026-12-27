package ma.fiq.identity.model;



import static ma.fiq.common.Limits.*;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Dto {
    private Dto() {}

    public record RegisterRequest(
        @NotBlank @Size(min = NAME_MIN, max = NAME_MAX) String name,
        @NotBlank @Email @Size(max = EMAIL_MAX) String email,
        @NotBlank @Size(min = PASSWORD_MIN, max = PASSWORD_MAX) String password,
        @NotNull @Pattern(regexp = "en|fr|ar|ary") String language) {}

    public record EmailRequest(@NotBlank @Email @Size(max = EMAIL_MAX) String email) {}

    public record TokenRequest(@NotBlank @Size(max = TOKEN_MAX) String token) {}

    public record ResetPasswordRequest(@NotBlank @Size(max = TOKEN_MAX) String token, @NotBlank @Size(min = PASSWORD_MIN, max = PASSWORD_MAX) String password) {}

    public record ChangePasswordRequest(@NotBlank @Size(max = PASSWORD_MAX) String currentPassword, @NotBlank @Size(min = PASSWORD_MIN, max = PASSWORD_MAX) String newPassword) {}

    public record LoginRequest(@NotBlank @Email @Size(max = EMAIL_MAX) String email, @NotBlank @Size(max = PASSWORD_MAX) String password) {}

    public record InternalLogin(@NotBlank String email, @NotBlank String password, String ip, String agent) {}

    public record InternalGuest(@NotNull @Pattern(regexp = "en|fr|ar|ary") String language, String ip, String agent) {}

    public record InternalOAuth(@NotBlank String provider, @NotBlank String subject, @NotBlank String email, String name, boolean emailVerified, String ip, String agent) {}

    public record Principal(UUID id, String email, String name, List<String> roles) {}

    public record SecurityEventView(String type, String ip, String agent, Instant at) {}

    public record AdminUser(UUID id, String email, String name, String role, String status, boolean emailVerified, boolean demo, Instant createdAt) {}

    public record StatusRequest(@NotNull @Pattern(regexp = "ACTIVE|SUSPENDED") String status) {}
}
