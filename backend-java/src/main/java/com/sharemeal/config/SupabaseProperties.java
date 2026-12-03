package com.sharemeal.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;
import java.net.URI;

@Validated
@ConfigurationProperties("supabase")
public record SupabaseProperties(@NotBlank String url, @NotBlank String serviceKey) {
    @AssertTrue(message = "SUPABASE_URL must be an HTTPS origin (HTTP is allowed only for loopback development)")
    public boolean isValidOrigin() {
        try {
            URI uri = URI.create(url);
            return uri.getHost() != null && uri.getUserInfo() == null && uri.getQuery() == null
                && uri.getFragment() == null && (uri.getPath().isEmpty() || uri.getPath().equals("/"))
                && ("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme())
                    && java.util.Set.of("localhost", "127.0.0.1", "::1", "[::1]").contains(uri.getHost())));
        } catch (Exception e) { return false; }
    }
    @Override public String toString() { return "SupabaseProperties[redacted]"; }
}
