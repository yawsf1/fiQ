package ma.fiq.gateway.controller;

import java.util.List;
import ma.fiq.gateway.model.Dto.*;
import ma.fiq.gateway.service.HealthService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HealthController {
    private final HealthService health;

    HealthController(HealthService health) {
        this.health = health;
    }

    @GetMapping("/api/v1/admin/services")
    List<ServiceHealth> services() throws InterruptedException {
        return health.services();
    }
}
