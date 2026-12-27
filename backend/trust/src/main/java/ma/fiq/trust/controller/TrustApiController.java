package ma.fiq.trust.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import ma.fiq.common.web.PageResult;
import ma.fiq.trust.model.Dto.*;
import ma.fiq.trust.service.KeyService;
import ma.fiq.trust.service.NetworkService;
import ma.fiq.trust.service.TrustService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/trust/v1")
@Tag(name = "Trust Check", description = "Authenticate with the X-API-Key header.")
class TrustApiController {
    private final TrustService service;
    private final NetworkService network;
    private final KeyService keys;

    TrustApiController(TrustService service, NetworkService network, KeyService keys) {
        this.service = service;
        this.network = network;
        this.keys = keys;
    }

    private KeyService.Client client(HttpServletRequest request, Scope scope) {
        return keys.admit(request.getHeader("X-API-Key"), scope, request.getHeader("X-Client-Address")); // set by the gateway, which replaces whatever the caller sent
    }

    @PostMapping("/checks")
    @Operation(summary = "Check a link, domain, phone number or account reference")
    CheckResponse check(HttpServletRequest request, @Valid @RequestBody CheckRequest q) {
        return service.check(client(request, Scope.CHECKS), q);
    }

    @PostMapping("/transactions/assess")
    @Operation(summary = "Assess a transfer before it is executed")
    TransactionResponse assess(HttpServletRequest request, @Valid @RequestBody TransactionRequest q) {
        return service.assess(client(request, Scope.TRANSACTIONS), q);
    }

    @GetMapping("/alerts")
    @Operation(summary = "Accounts your customers paid that have since become dangerous")
    PageResult<AlertView> alerts(HttpServletRequest request, @RequestParam(defaultValue = "0") @Min(0) int page) {
        return network.alerts(client(request, Scope.TRANSACTIONS).orgId(), true, page);
    }

    @GetMapping("/usage")
    @Operation(summary = "Calls used this month")
    QuotaView usage(HttpServletRequest request) {
        return service.quota(client(request, Scope.USAGE).orgId());
    }
}
