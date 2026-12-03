package com.sharemeal.donation;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import static com.sharemeal.common.validation.RequestFields.of;

public record DonationRequest(JsonNode food_type,JsonNode quantity,JsonNode address,JsonNode image_path,
                              JsonNode latitude,JsonNode longitude,JsonNode expiry_time) {
    public ObjectNode fields() {
        return of("food_type",food_type,"quantity",quantity,"address",address,"image_path",image_path,
            "latitude",latitude,"longitude",longitude,"expiry_time",expiry_time);
    }
}
