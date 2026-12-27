package ma.fiq.gateway.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.gateway.SessionUser;
import ma.fiq.gateway.model.Dto.*;
import ma.fiq.gateway.security.GatewaySecurity;
import ma.fiq.gateway.service.AuthService;
import ma.fiq.gateway.service.Sessions;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
class AuthController {
    private final AuthService auth;
    private final Sessions sessions;

    AuthController(AuthService auth, Sessions sessions) {
        this.auth = auth;
        this.sessions = sessions;
    }

    @PostMapping("/api/v1/auth/login")
    Me login(@Valid @RequestBody LoginRequest r, HttpServletRequest request, HttpServletResponse response) {
        return start(auth.login(r, request.getRemoteAddr(), request.getHeader("User-Agent")), request, response);
    }

    @PostMapping("/api/v1/auth/guest")
    Me guest(@Valid @RequestBody GuestRequest r, HttpServletRequest request, HttpServletResponse response) {
        return start(auth.guest(r, request.getRemoteAddr(), request.getHeader("User-Agent")), request, response);
    }

    /** First call of every page load; touching the token makes the CSRF cookie appear. */
    @GetMapping("/api/v1/auth/session")
    Bootstrap session(CsrfToken csrf) {
        csrf.getToken();
        return auth.bootstrap(SessionUser.current());
    }

    private Me start(SessionUser user, HttpServletRequest request, HttpServletResponse response) {
        sessions.start(user, request, response);
        return auth.me(user);
    }

    private static SessionUser require() {
        SessionUser user = SessionUser.current();
        if (user == null) throw new ApiException(ErrorCode.UNAUTHENTICATED);
        return user;
    }

    @PostMapping("/api/v1/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        GatewaySecurity.clearCookie(response, "FIQ_SESSION");
    }

    @GetMapping("/api/v1/auth/sessions")
    List<Sessions.View> sessions(HttpServletRequest request) {
        return sessions.list(require(), request.getSession().getId());
    }

    @DeleteMapping("/api/v1/auth/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void end(@PathVariable String id) {
        if (!sessions.end(require(), id)) throw ApiException.notFound();
    }
}
