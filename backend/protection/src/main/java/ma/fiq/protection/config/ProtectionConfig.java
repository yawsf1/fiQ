package ma.fiq.protection.config;

import ma.fiq.common.events.Events;
import ma.fiq.common.events.Messaging;
import ma.fiq.protection.model.Dto.*;
import ma.fiq.protection.repository.NotificationRepository;
import org.springframework.amqp.core.Declarables;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.*;

@Configuration(proxyBeanMethods = false)
class ProtectionConfig {
    @Bean
    Declarables notificationQueue() {
        return Messaging.queue("protection.notifications", Events.NOTIFY);
    }

    @Bean
    @ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
    ApplicationRunner demoNotifications(NotificationRepository notifications) {
        return args -> notifications.createDemo();
    }
}
