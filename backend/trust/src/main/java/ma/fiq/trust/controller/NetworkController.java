package ma.fiq.trust.controller;

import ma.fiq.trust.model.Dto.*;
import ma.fiq.trust.service.NetworkService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/public/network")
class NetworkController {
    private final NetworkService network;

    NetworkController(NetworkService network) {
        this.network = network;
    }

    @GetMapping
    Network network() {
        return network.stats();
    }
}
