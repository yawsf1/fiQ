package ma.fiq.identity;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.security.Actor;
import ma.fiq.common.web.PageResult;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class IdentityController {
    private final IdentityService service;
    private final UserRepository users;

    IdentityController(IdentityService service, UserRepository users) {
        this.service = service;
        this.users = users;
    }

    @PostMapping("/api/v1/public/identity/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void register(@Valid @RequestBody Dto.RegisterRequest r) {
        service.register(r);
    }

    @PostMapping("/api/v1/public/identity/resend-verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void resend(@Valid @RequestBody Dto.EmailRequest r) {
        service.resendVerification(r.email());
    }

    @PostMapping("/api/v1/public/identity/verify-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void verify(@Valid @RequestBody Dto.TokenRequest r) {
        service.verifyEmail(r.token());
    }

    @PostMapping("/api/v1/public/identity/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgot(@Valid @RequestBody Dto.EmailRequest r) {
        service.forgot(r.email());
    }

    @PostMapping("/api/v1/public/identity/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody Dto.ResetPasswordRequest r) {
        service.reset(r);
    }

    @PostMapping("/api/v1/identity/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@Valid @RequestBody Dto.ChangePasswordRequest r) {
        service.changePassword(Actor.current().id(), r);
    }

    @GetMapping("/api/v1/identity/security-events")
    List<Dto.SecurityEventView> events() {
        return service.events(Actor.current().id());
    }

    @GetMapping("/api/v1/admin/users")
    @PreAuthorize("hasRole('ADMIN')")
    PageResult<Dto.AdminUser> list(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page) {
        var request = PageRequest.of(Math.max(page, 0), 20, Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResult.of(users.findByEmailContainingOrNameContainingIgnoreCase(q.toLowerCase(), q, request),
            u -> new Dto.AdminUser(u.getId(), u.getEmail(), u.getName(), u.getRole(), u.getStatus(), u.isEmailVerified(), u.isDemo(), u.getCreatedAt()));
    }

    @PutMapping("/api/v1/admin/users/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void status(@PathVariable UUID id, @Valid @RequestBody Dto.StatusRequest r) {
        service.setStatus(Actor.current().id(), id, r.status());
    }

    @PostMapping("/internal/identity/login")
    Dto.Principal login(@Valid @RequestBody Dto.InternalLogin r) {
        return service.login(r);
    }

    @PostMapping("/internal/identity/guest")
    Dto.Principal guest(@Valid @RequestBody Dto.InternalGuest r) {
        return service.guest(r);
    }

    @PostMapping("/internal/identity/oauth")
    Dto.Principal oauth(@Valid @RequestBody Dto.InternalOAuth r) {
        return service.oauth(r);
    }
}
