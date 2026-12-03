package com.sharemeal.pickup;

import com.sharemeal.security.Actor;
import tools.jackson.databind.JsonNode;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pickups")
public class PickupController {
    private final PickupService service;
    public PickupController(PickupService service) { this.service=service; }
    @GetMapping public PickupService.Pickups list(@AuthenticationPrincipal Actor a) { return service.list(a); }
    @PatchMapping("/{id}/complete") public JsonNode complete(@AuthenticationPrincipal Actor a,@PathVariable String id) { return service.change(a,id,"complete"); }
    @PatchMapping("/{id}/cancel") public JsonNode cancel(@AuthenticationPrincipal Actor a,@PathVariable String id) { return service.change(a,id,"cancel"); }
}
