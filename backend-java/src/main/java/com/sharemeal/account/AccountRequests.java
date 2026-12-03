package com.sharemeal.account;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import static com.sharemeal.common.validation.RequestFields.of;

/** JsonNode fields preserve missing/null and legacy numeric-string validation semantics. */
public final class AccountRequests {
    private AccountRequests() { }
    public record Registration(JsonNode role,JsonNode phone,JsonNode organizationData) {
        public ObjectNode fields() { return of("role",role,"phone",phone,"organizationData",organizationData); }
    }
    public record Preferences(JsonNode notification_radius_km) {
        public ObjectNode fields() { return of("notification_radius_km",notification_radius_km); }
    }
    public record PushToken(JsonNode expo_push_token) {
        public ObjectNode fields() { return of("expo_push_token",expo_push_token); }
    }
}
