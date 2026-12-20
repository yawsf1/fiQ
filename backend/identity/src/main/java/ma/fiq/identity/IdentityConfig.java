package ma.fiq.identity;

import ma.fiq.common.Demo;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
class IdentityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8(); // Argon2id
    }

    @Bean
    @ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
    ApplicationRunner demoUsers(UserRepository users, PasswordEncoder passwords, Outbox outbox, TransactionTemplate tx, @Value("${fiq.demo-password}") String password) {
        return args -> tx.executeWithoutResult(s -> {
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
        });
    }
}
