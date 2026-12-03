package com.sharemeal.request;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import static com.sharemeal.common.validation.RequestFields.of;

public final class RequestInputs {
    private RequestInputs() { }
    public record Create(JsonNode donation_id) {
        public ObjectNode fields() { return of("donation_id",donation_id); }
    }
    public record Decision(JsonNode scheduled_time) {
        public ObjectNode fields() { return of("scheduled_time",scheduled_time); }
    }
}
