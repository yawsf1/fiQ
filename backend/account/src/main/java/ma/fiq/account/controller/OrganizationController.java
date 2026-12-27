package ma.fiq.account.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import ma.fiq.account.service.AccountService;
import ma.fiq.common.security.Actor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
class OrganizationController {
    private final AccountService accounts;

    OrganizationController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/api/v1/orgs")
    List<OrgView> orgs() {
        return accounts.organizations(Actor.current().id());
    }

    @PostMapping("/api/v1/orgs")
    @ResponseStatus(HttpStatus.CREATED)
    OrgView createOrg(@Valid @RequestBody OrgRequest r) {
        return accounts.createOrganization(Actor.current(), r);
    }

    @PutMapping("/api/v1/orgs/{orgId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateOrg(@PathVariable UUID orgId, @Valid @RequestBody OrgRequest r) {
        accounts.updateOrganization(Actor.current(), orgId, r);
    }

    @GetMapping("/api/v1/orgs/{orgId}/members")
    List<Member> members(@PathVariable UUID orgId) {
        return accounts.members(Actor.current(), orgId);
    }

    @PutMapping("/api/v1/orgs/{orgId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void role(@PathVariable UUID orgId, @PathVariable UUID userId, @Valid @RequestBody RoleRequest r) {
        accounts.changeRole(Actor.current(), orgId, userId, r.role());
    }

    @DeleteMapping("/api/v1/orgs/{orgId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeMember(@PathVariable UUID orgId, @PathVariable UUID userId) {
        accounts.removeMember(Actor.current(), orgId, userId);
    }

    @GetMapping("/api/v1/orgs/{orgId}/invitations")
    List<Invitation> orgInvitations(@PathVariable UUID orgId) {
        return accounts.orgInvitations(Actor.current(), orgId);
    }

    @PostMapping("/api/v1/orgs/{orgId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    void inviteOrg(@PathVariable UUID orgId, @Valid @RequestBody OrgInviteRequest r) {
        accounts.inviteToOrganization(Actor.current(), orgId, r);
    }

    @DeleteMapping("/api/v1/orgs/{orgId}/invitations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeOrgInvite(@PathVariable UUID orgId, @PathVariable UUID id) {
        accounts.revokeOrgInvitation(Actor.current(), orgId, id);
    }

    @GetMapping("/api/v1/orgs/{orgId}/audit")
    List<AuditView> audit(@PathVariable UUID orgId) {
        return accounts.audit(Actor.current(), orgId);
    }
}
