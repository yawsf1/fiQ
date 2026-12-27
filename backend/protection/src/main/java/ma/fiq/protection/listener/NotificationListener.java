package ma.fiq.protection.listener;

import ma.fiq.common.events.Events;
import ma.fiq.protection.model.Dto.*;
import ma.fiq.protection.service.NotificationService;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;

@Component
class NotificationListener {
    private final ma.fiq.common.events.Inbox inbox;
    private final NotificationService notifications;

    NotificationListener(ma.fiq.common.events.Inbox inbox, NotificationService notifications) {
        this.inbox = inbox;
        this.notifications = notifications;
    }

    @RabbitListener(queues = "protection.notifications")
    void notify(Message m) {
        inbox.handle(m, "protection.notifications", Events.Notify.class, notifications::deliver);
    }
}
