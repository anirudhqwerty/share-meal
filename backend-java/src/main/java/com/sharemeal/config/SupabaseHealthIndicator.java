package com.sharemeal.config;

import com.sharemeal.integration.supabase.SupabaseGateway;
import com.sharemeal.common.validation.Values;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("supabase")
public class SupabaseHealthIndicator implements HealthIndicator {
    private final SupabaseGateway db;
    public SupabaseHealthIndicator(SupabaseGateway db) { this.db=db; }
    @Override public Health health() {
        try { db.select("app_users",Values.query("select","id","limit","0")); db.authHealth(); return Health.up().build(); }
        catch(Exception e) { return Health.down().build(); }
    }
}
