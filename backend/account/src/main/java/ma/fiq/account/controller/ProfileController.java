package ma.fiq.account.controller;

import jakarta.validation.Valid;
import ma.fiq.account.model.Dto.*;
import ma.fiq.account.service.AccountService;
import ma.fiq.common.security.Actor;
import org.springframework.web.bind.annotation.*;

@RestController
class ProfileController {
    private final AccountService accounts;

    ProfileController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/api/v1/account/overview")
    Overview overview() {
        return accounts.overview(Actor.current());
    }

    @PutMapping("/api/v1/account/profile")
    Profile update(@Valid @RequestBody ProfileRequest r) {
        return accounts.updateProfile(Actor.current(), r);
    }
}
