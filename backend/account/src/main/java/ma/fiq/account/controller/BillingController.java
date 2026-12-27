package ma.fiq.account.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import ma.fiq.account.service.AccountService;
import ma.fiq.account.service.BillingService;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.security.Actor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
class BillingController {
    private final AccountService accounts;
    private final BillingService billing;

    BillingController(AccountService accounts, BillingService billing) {
        this.accounts = accounts;
        this.billing = billing;
    }

    @GetMapping("/api/v1/public/plans")
    List<Plan> plans() {
        return billing.plans();
    }

    /** Reading billing needs membership; spending needs the OWNER role. */
    private OwnerType authorize(UUID orgId, boolean write) {
        if (orgId == null) return OwnerType.USER;
        accounts.require(orgId, Actor.current().id(), write ? java.util.Set.of(OrgRole.OWNER) : AccountService.MANAGERS);
        return OwnerType.ORG;
    }

    private static UUID owner(UUID orgId) {
        return orgId == null ? Actor.current().id() : orgId;
    }

    @GetMapping("/api/v1/billing")
    Billing billing(@RequestParam(required = false) UUID orgId) {
        return billing.billing(authorize(orgId, false), owner(orgId));
    }

    @PostMapping("/api/v1/billing/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    PaymentView checkout(@Valid @RequestBody CheckoutRequest r) {
        return billing.checkout(Actor.current(), authorize(r.orgId(), true), owner(r.orgId()), r);
    }

    private void authorizePayment(UUID id, boolean write) {
        var p = billing.find(id, false);
        if (p.type() == OwnerType.ORG) authorize(p.owner(), write);
        else if (!p.owner().equals(Actor.current().id())) throw ApiException.notFound();
    }

    @GetMapping("/api/v1/billing/payments/{id}")
    PaymentView payment(@PathVariable UUID id) {
        authorizePayment(id, false);
        return billing.find(id, false).payment();
    }

    @PostMapping("/api/v1/billing/payments/{id}/confirm")
    PaymentView confirm(@PathVariable UUID id, @Valid @RequestBody ConfirmRequest r) {
        authorizePayment(id, true);
        return billing.confirm(id, r.method());
    }

    @PostMapping("/api/v1/billing/payments/{id}/cancel")
    PaymentView cancelPayment(@PathVariable UUID id) {
        authorizePayment(id, true);
        return billing.cancelPayment(id);
    }

    @PostMapping("/api/v1/billing/payments/{id}/refund")
    PaymentView refund(@PathVariable UUID id) {
        authorizePayment(id, true);
        return billing.refund(id);
    }

    @PostMapping("/api/v1/billing/subscription/{action}")
    Billing subscription(@PathVariable String action, @RequestParam(required = false) UUID orgId, @RequestParam(required = false) PlanCode plan) {
        OwnerType type = authorize(orgId, true);
        UUID owner = owner(orgId);
        switch (action) {
            case "cancel" -> billing.cancel(type, owner);
            case "resume" -> billing.resume(type, owner);
            case "simulate-renewal" -> billing.simulateRenewal(type, owner);
            case "downgrade" -> {
                if (plan == null) throw ApiException.field("plan", "REQUIRED", "validation.required", Map.of());
                billing.downgrade(type, owner, plan);
            }
            default -> throw ApiException.notFound();
        }
        return billing.billing(type, owner);
    }
}
