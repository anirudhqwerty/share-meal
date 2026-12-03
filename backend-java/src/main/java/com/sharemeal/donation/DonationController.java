package com.sharemeal.donation;

import com.sharemeal.common.validation.Values;
import com.sharemeal.security.Actor;
import tools.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/donations")
public class DonationController {
    private final DonationService service;
    public DonationController(DonationService service) { this.service=service; }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public DonationService.Donation create(@AuthenticationPrincipal Actor a,@RequestBody(required=false) DonationRequest b) { return service.create(a,b==null?Values.object():b.fields()); }
    @GetMapping public DonationService.Donations list(@AuthenticationPrincipal Actor a,@RequestParam(required=false) String lat,@RequestParam(required=false) String lng,@RequestParam(required=false) String radius) { return service.list(a,lat,lng,radius); }
    @GetMapping("/{id}") public DonationService.Detail detail(@AuthenticationPrincipal Actor a,@PathVariable String id) { return service.detail(a,id); }
    @PatchMapping("/{id}/expire") public JsonNode expire(@AuthenticationPrincipal Actor a,@PathVariable String id) { return service.expire(a,id); }
}
