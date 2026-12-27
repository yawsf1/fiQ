package ma.fiq.account.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import ma.fiq.account.service.FamilyService;
import ma.fiq.common.security.Actor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
class FamilyController {
    private final FamilyService families;

    FamilyController(FamilyService families) {
        this.families = families;
    }

    @GetMapping("/api/v1/family")
    FamilyView family() {
        return families.view(Actor.current());
    }

    @PostMapping("/api/v1/family")
    @ResponseStatus(HttpStatus.CREATED)
    FamilyView createFamily(@Valid @RequestBody FamilyRequest r) {
        return families.create(Actor.current(), r);
    }

    @PostMapping("/api/v1/family/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    void inviteFamily(@Valid @RequestBody FamilyInviteRequest r) {
        families.invite(Actor.current(), r);
    }

    @DeleteMapping("/api/v1/family/invitations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeFamilyInvite(@PathVariable UUID id) {
        families.revokeInvitation(Actor.current(), id);
    }

    @PutMapping("/api/v1/family/consent")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void consent(@Valid @RequestBody ConsentRequest r) {
        families.consent(Actor.current(), r);
    }

    @PostMapping("/api/v1/family/alerts")
    @ResponseStatus(HttpStatus.CREATED)
    void share(@Valid @RequestBody ShareRequest r) {
        families.share(Actor.current(), r);
    }

    @DeleteMapping("/api/v1/family/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeFamilyMember(@PathVariable UUID userId) {
        families.remove(Actor.current(), userId);
    }
}
