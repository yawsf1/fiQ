package ma.fiq.protection.controller;

import java.util.UUID;
import ma.fiq.common.security.Actor;
import ma.fiq.protection.model.Dto.*;
import ma.fiq.protection.service.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
class NotificationController {
    private final NotificationService notifications;

    NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping("/api/v1/notifications")
    Inbox inbox() {
        return notifications.inbox(Actor.current().id());
    }

    @PostMapping("/api/v1/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@PathVariable UUID id) {
        notifications.read(Actor.current().id(), id);
    }

    @PostMapping("/api/v1/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void readAll() {
        notifications.readAll(Actor.current().id());
    }
}
