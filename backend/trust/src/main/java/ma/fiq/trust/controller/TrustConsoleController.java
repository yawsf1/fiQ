package ma.fiq.trust.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import ma.fiq.common.web.PageResult;
import ma.fiq.trust.model.Dto.*;
import ma.fiq.trust.service.KeyService;
import ma.fiq.trust.service.NetworkService;
import ma.fiq.trust.service.Organizations;
import ma.fiq.trust.service.TrustService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/orgs/{orgId}")
class TrustConsoleController {
    private final TrustService service;
    private final NetworkService network;
    private final KeyService keys;
    private final Organizations organizations;

    TrustConsoleController(TrustService service, NetworkService network, KeyService keys, Organizations organizations) {
        this.service = service;
        this.network = network;
        this.keys = keys;
        this.organizations = organizations;
    }

    @GetMapping("/keys")
    List<KeyView> keys(@PathVariable UUID orgId) {
        organizations.require(orgId, Organizations.KEY_MANAGERS);
        return keys.list(orgId);
    }

    @PostMapping("/keys")
    @ResponseStatus(HttpStatus.CREATED)
    NewKey create(@PathVariable UUID orgId, @Valid @RequestBody KeyRequest r) {
        organizations.require(orgId, Organizations.KEY_MANAGERS);
        return keys.create(orgId, r.name(), r.scopes(), r.expiresInDays() == null ? null : Duration.ofDays(r.expiresInDays()), false, r.allowedAddresses() == null ? List.of() : r.allowedAddresses());
    }

    @PostMapping("/keys/{id}/rotate")
    NewKey rotate(@PathVariable UUID orgId, @PathVariable UUID id) {
        organizations.require(orgId, Organizations.KEY_MANAGERS);
        return keys.rotate(orgId, id);
    }

    @DeleteMapping("/keys/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID orgId, @PathVariable UUID id) {
        organizations.require(orgId, Organizations.KEY_MANAGERS);
        keys.revoke(orgId, id);
    }

    /** A 15-minute key for the bank simulator, so the page calls the public API exactly as a bank would. */
    @PostMapping("/simulator-key")
    @ResponseStatus(HttpStatus.CREATED)
    NewKey simulator(@PathVariable UUID orgId) {
        organizations.require(orgId, Organizations.ANALYSTS);
        return keys.create(orgId, "Simulator", Set.of(Scope.TRANSACTIONS, Scope.CHECKS), Duration.ofMinutes(15), true, List.of());
    }

    @GetMapping("/usage")
    Usage usage(@PathVariable UUID orgId) {
        organizations.require(orgId, Organizations.ANY);
        return service.usage(orgId);
    }

    @GetMapping("/checks")
    PageResult<CheckItem> checks(@PathVariable UUID orgId, @RequestParam(required = false) Verdict verdict, @RequestParam(defaultValue = "0") @Min(0) int page) {
        organizations.require(orgId, Organizations.ANY);
        return service.history(orgId, verdict, page);
    }

    @GetMapping("/alerts")
    PageResult<AlertView> alerts(@PathVariable UUID orgId, @RequestParam(defaultValue = "false") boolean open, @RequestParam(defaultValue = "0") @Min(0) int page) {
        organizations.require(orgId, Organizations.ANY);
        return network.alerts(orgId, open, page);
    }

    @PostMapping("/alerts/{id}/outcome")
    AlertView handle(@PathVariable UUID orgId, @PathVariable UUID id, @Valid @RequestBody HandleRequest r) {
        organizations.require(orgId, Organizations.ANALYSTS);
        return network.handle(orgId, id, r.outcome());
    }

    @GetMapping("/key-audit")
    List<AuditItem> audit(@PathVariable UUID orgId) {
        organizations.require(orgId, Organizations.KEY_MANAGERS);
        return keys.auditOf(orgId);
    }
}
