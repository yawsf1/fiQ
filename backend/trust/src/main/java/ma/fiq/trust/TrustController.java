package ma.fiq.trust;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.web.PageResult;
import ma.fiq.trust.Dto.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/trust/v1")
@Tag(name = "Trust Check", description = "Authenticate with the X-API-Key header.")
class TrustApiController {
    private static final int PER_MINUTE = 120;
    private final TrustService service;
    private final NetworkService network;
    private final KeyService keys;
    private final StringRedisTemplate redis;

    TrustApiController(TrustService service, NetworkService network, KeyService keys, StringRedisTemplate redis) {
        this.service = service;
        this.network = network;
        this.keys = keys;
        this.redis = redis;
    }

    private KeyService.Client client(HttpServletRequest request, Scope scope) {
        KeyService.Client c = keys.authenticate(request.getHeader("X-API-Key"));
        if (!c.scopes().contains(scope)) throw new ApiException(ErrorCode.MISSING_SCOPE, java.util.Map.of("scope", scope));
        String bucket = "fiq:rate:key:" + c.keyId() + ":" + System.currentTimeMillis() / 60_000;
        Long n = redis.opsForValue().increment(bucket);
        if (n != null && n == 1) redis.expire(bucket, Duration.ofMinutes(2));
        if (n != null && n > PER_MINUTE) throw new ApiException(ErrorCode.RATE_LIMITED);
        return c;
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
        return keys.create(orgId, r.name(), r.scopes(), r.expiresInDays() == null ? null : Duration.ofDays(r.expiresInDays()), false);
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
        return keys.create(orgId, "Simulator", Set.of(Scope.TRANSACTIONS, Scope.CHECKS), Duration.ofMinutes(15), true);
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
