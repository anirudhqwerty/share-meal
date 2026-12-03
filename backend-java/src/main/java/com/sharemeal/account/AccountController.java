package com.sharemeal.account;

import com.sharemeal.security.Actor;
import com.sharemeal.common.validation.Values;
import tools.jackson.databind.JsonNode;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AccountController {
    private final AccountService service;
    public AccountController(AccountService service) { this.service=service; }
    @PostMapping("/register") public AccountService.Registration register(@AuthenticationPrincipal Actor actor,@RequestBody(required=false) AccountRequests.Registration body) { return service.register(actor,body==null?Values.object():body.fields()); }
    @GetMapping("/me") public AccountService.Account me(@AuthenticationPrincipal Actor actor) { return service.me(actor); }
    @PatchMapping("/preferences") public AccountService.Profile preferences(@AuthenticationPrincipal Actor actor,@RequestBody(required=false) AccountRequests.Preferences body) { return service.preferences(actor,body==null?Values.object():body.fields()); }
    @PatchMapping("/push-token") public AccountService.Success pushToken(@AuthenticationPrincipal Actor actor,@RequestBody(required=false) AccountRequests.PushToken body) { return service.pushToken(actor,body==null?Values.object():body.fields()); }
}
