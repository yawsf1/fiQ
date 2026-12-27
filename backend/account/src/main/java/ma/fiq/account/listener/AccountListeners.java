package ma.fiq.account.listener;

import ma.fiq.account.service.AccountService;
import ma.fiq.account.service.BillingService;
import ma.fiq.account.service.FamilyService;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Inbox;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
class AccountListeners {
    private final Inbox inbox;
    private final AccountService accounts;
    private final BillingService billing;
    private final FamilyService families;

    AccountListeners(Inbox inbox, AccountService accounts, BillingService billing, FamilyService families) {
        this.inbox = inbox;
        this.accounts = accounts;
        this.billing = billing;
        this.families = families;
    }

    @RabbitListener(queues = "account.users")
    void registered(Message m) {
        inbox.handle(m, "account.users", Events.UserRegistered.class, e -> accounts.createProfile(e.userId(), e.email(), e.name(), e.language()));
    }

    @RabbitListener(queues = "account.payment-simulator")
    void payment(Message m) {
        inbox.handle(m, "account.payment-simulator", Events.PaymentProcessing.class, e -> billing.settle(e.paymentId()));
    }

    @RabbitListener(queues = "account.family-alerts")
    void analyzed(Message m) {
        inbox.handle(m, "account.family-alerts", Events.SubmissionAnalyzed.class, families::onAnalyzed);
    }

    @RabbitListener(queues = "account.payment-alerts")
    void paymentsAtRisk(Message m) {
        inbox.handle(m, "account.payment-alerts", Events.PaymentsAtRisk.class, accounts::onPaymentsAtRisk);
    }

    @RabbitListener(queues = "account.campaign-alerts")
    void campaign(Message m) {
        inbox.handle(m, "account.campaign-alerts", Events.CampaignVerified.class, accounts::onCampaignVerified);
    }
}
