package ma.fiq.identity.service;

import ma.fiq.common.Demo;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.identity.model.User;
import ma.fiq.identity.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/** The accounts of the demonstration. */
@Service
@ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
public class DemoUsers {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final Outbox outbox;
    private final String password;

    public DemoUsers(UserRepository users, PasswordEncoder passwords, Outbox outbox, @Value("${fiq.demo-password}") String password) {
        this.users = users;
        this.passwords = passwords;
        this.outbox = outbox;
        this.password = password;
    }

    @Transactional
    public void create() {
        for (Demo.User d : Demo.USERS) {
            if (users.existsById(d.id())) continue;
            User u = new User();
            u.setId(d.id());
            u.setEmail(d.email());
            u.setName(d.name());
            u.setRole(d.role());
            u.setLanguage(d.language());
            u.setEmailVerified(true);
            u.setDemo(true);
            u.setPasswordHash(passwords.encode(password));
            users.save(u);
            outbox.publish(Events.USER_REGISTERED, new Events.UserRegistered(u.getId(), u.getEmail(), u.getName(), u.getLanguage()));
        }
    }
}
