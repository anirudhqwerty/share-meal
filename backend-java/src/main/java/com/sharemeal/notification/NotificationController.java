package com.sharemeal.notification;

import com.sharemeal.security.Actor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService service;
    public NotificationController(NotificationService service) { this.service=service; }
    @GetMapping public NotificationService.Page list(@AuthenticationPrincipal Actor a,@RequestParam(required=false) String cursor) { return service.list(a,cursor); }
    @PatchMapping("/{id}/read") public NotificationService.Success read(@AuthenticationPrincipal Actor a,@PathVariable String id) { return service.read(a,id); }
    @PatchMapping("/read-all") public NotificationService.Success all(@AuthenticationPrincipal Actor a) { return service.readAll(a); }
}
