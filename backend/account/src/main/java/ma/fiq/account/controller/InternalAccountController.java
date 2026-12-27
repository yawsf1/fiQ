package ma.fiq.account.controller;

import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import ma.fiq.account.service.AccountService;
import ma.fiq.account.service.BillingService;
import org.springframework.web.bind.annotation.*;

@RestController
class InternalAccountController {
    private final AccountService accounts;
    private final BillingService billing;

    InternalAccountController(AccountService accounts, BillingService billing) {
        this.accounts = accounts;
        this.billing = billing;
    }

    @GetMapping("/internal/users/{id}/entitlements")
    Entitlements userEntitlements(@PathVariable UUID id) {
        return billing.entitlements(OwnerType.USER, id);
    }

    @GetMapping("/internal/orgs/{id}/entitlements")
    Entitlements orgEntitlements(@PathVariable UUID id) {
        return billing.entitlements(OwnerType.ORG, id);
    }

    @GetMapping("/internal/users/{id}/contribution")
    Contribution contribution(@PathVariable UUID id) {
        return accounts.contribution(id);
    }

    @GetMapping("/internal/orgs/{id}/members/{userId}")
    Membership membership(@PathVariable UUID id, @PathVariable UUID userId) {
        return accounts.membership(id, userId);
    }
}
