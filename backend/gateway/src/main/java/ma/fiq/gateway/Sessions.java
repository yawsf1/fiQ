package ma.fiq.gateway;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.List;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;

@Component
class Sessions {
    private final SecurityContextRepository contexts;
    private final FindByIndexNameSessionRepository<? extends Session> repository;

    Sessions(SecurityContextRepository contexts, FindByIndexNameSessionRepository<? extends Session> repository) {
        this.contexts = contexts;
        this.repository = repository;
    }

    record View(String id, String agent, Instant startedAt, Instant lastSeenAt, boolean current) {}

    void start(SessionUser user, HttpServletRequest request, HttpServletResponse response) {
        // A brand-new session id: anything an attacker planted before sign-in is worthless afterwards.
        var old = request.getSession(false);
        if (old != null) old.invalidate();
        var session = request.getSession(true);
        session.setAttribute("authenticatedAt", GatewaySecurity.now());
        String agent = request.getHeader("User-Agent");
        session.setAttribute("agent", agent == null ? "" : agent.substring(0, Math.min(160, agent.length())));
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new SessionUser.Token(user));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }

    /** Public ids are hashes: the list must not hand out usable session ids. */
    List<View> list(SessionUser user, String currentId) {
        return repository.findByPrincipalName(user.id().toString()).values().stream()
            .map(s -> new View(publicId(s.getId()), s.getAttribute("agent"), s.getCreationTime(), s.getLastAccessedTime(), s.getId().equals(currentId)))
            .sorted((a, b) -> b.lastSeenAt().compareTo(a.lastSeenAt())).toList();
    }

    boolean end(SessionUser user, String publicId) {
        for (String id : repository.findByPrincipalName(user.id().toString()).keySet()) {
            if (publicId(id).equals(publicId)) {
                repository.deleteById(id);
                return true;
            }
        }
        return false;
    }

    private static String publicId(String id) {
        return ma.fiq.common.security.Hashes.sha256(id).substring(0, 16);
    }
}
