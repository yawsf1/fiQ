package ma.fiq.identity.config;

import ma.fiq.identity.service.DemoUsers;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration(proxyBeanMethods = false)
class IdentityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8(); // Argon2id
    }

    @Bean
    @ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
    ApplicationRunner createDemoUsers(DemoUsers demo) {
        return args -> demo.create();
    }
}
