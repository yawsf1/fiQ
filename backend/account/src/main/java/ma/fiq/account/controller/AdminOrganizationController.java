package ma.fiq.account.controller;

import java.util.List;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import ma.fiq.account.service.AccountService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
class AdminOrganizationController {
    private final AccountService accounts;

    AdminOrganizationController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/api/v1/admin/organizations")
    @PreAuthorize("hasRole('ADMIN')")
    List<AdminOrg> adminOrgs() {
        return accounts.allOrganizations();
    }

    @DeleteMapping("/api/v1/admin/organizations/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteDemoOrg(@PathVariable UUID id) {
        accounts.deleteDemoOrganization(id);
    }
}
