package ma.fiq.account.controller;

import java.util.List;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import ma.fiq.account.service.AccountService;
import ma.fiq.common.security.Actor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
class InvitationController {
    private final AccountService accounts;

    InvitationController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/api/v1/invitations")
    List<Invitation> invitations() {
        return accounts.pendingFor(Actor.current());
    }

    @PostMapping("/api/v1/invitations/{id}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void accept(@PathVariable UUID id) {
        accounts.answer(Actor.current(), id, true);
    }

    @PostMapping("/api/v1/invitations/{id}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decline(@PathVariable UUID id) {
        accounts.answer(Actor.current(), id, false);
    }
}
