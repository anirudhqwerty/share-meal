package com.sharemeal.request;

import com.sharemeal.security.Actor;
import com.sharemeal.common.validation.Values;
import tools.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/requests")
public class RequestController {
    private final RequestService service;
    public RequestController(RequestService service) { this.service=service; }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public RequestService.Created create(@AuthenticationPrincipal Actor a,@RequestBody(required=false) RequestInputs.Create b) { return service.create(a,b==null?Values.object():b.fields()); }
    @GetMapping("/mine") public RequestService.Requests mine(@AuthenticationPrincipal Actor a) { return service.mine(a); }
    @PatchMapping("/{id}/approve") public JsonNode approve(@AuthenticationPrincipal Actor a,@PathVariable String id,@RequestBody(required=false) RequestInputs.Decision b) { return service.decide(a,id,"approve",b==null?Values.object():b.fields()); }
    @PatchMapping("/{id}/reject") public JsonNode reject(@AuthenticationPrincipal Actor a,@PathVariable String id,@RequestBody(required=false) RequestInputs.Decision b) { return service.decide(a,id,"reject",b==null?Values.object():b.fields()); }
}
