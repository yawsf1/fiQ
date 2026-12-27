package ma.fiq.account.config;

import java.time.Duration;
import ma.fiq.account.repository.DemoAccounts;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.client.ServiceClients;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Messaging;
import org.springframework.amqp.core.Declarables;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class AccountConfig {
    @Bean
    ServiceClient submissionClient(ServiceClients clients, @Value("${fiq.services.submission}") String url) {
        return clients.to("submission", url, Duration.ofSeconds(3));
    }

    @Bean
    Declarables accountQueues() {
        return Messaging.queue("account.users", Events.USER_REGISTERED);
    }

    @Bean
    Declarables billingQueues() {
        return Messaging.queue("account.payment-simulator", Events.PAYMENT_PROCESSING);
    }

    @Bean
    Declarables familyQueues() {
        return Messaging.queue("account.family-alerts", Events.SUBMISSION_ANALYZED);
    }

    /** Notifies reporters only if they asked for campaign alerts; preferences live here. */
    @Bean
    Declarables campaignQueues() {
        return Messaging.queue("account.campaign-alerts", Events.REPORTERS_ALERTED);
    }

    @Bean
    Declarables bankQueues() {
        return Messaging.queue("account.payment-alerts", Events.PAYMENTS_AT_RISK);
    }

    @Bean
    @org.springframework.core.annotation.Order(1)
    @ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
    ApplicationRunner createDemoPeople(DemoAccounts demo) {
        return args -> demo.createPeople();
    }

    @Bean
    @org.springframework.core.annotation.Order(2)
    @ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
    ApplicationRunner createDemoBanks(DemoAccounts demo) {
        return args -> demo.createBanks();
    }
}
