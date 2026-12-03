package com.sharemeal.config;

import com.sharemeal.common.validation.Values;
import java.time.Instant;
import org.springframework.web.bind.annotation.*;

@RestController
public class HealthController {
    public record Health(String status,String timestamp) { }
    @GetMapping("/api/health") public Health health() { return new Health("ok",Values.iso(Instant.now())); }
}
