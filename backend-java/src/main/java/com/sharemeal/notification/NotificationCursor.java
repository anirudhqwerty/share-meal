package com.sharemeal.notification;

import com.sharemeal.common.exception.ApiException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import static com.sharemeal.common.validation.Values.*;

public final class NotificationCursor {
    private final ObjectMapper json;
    public NotificationCursor(ObjectMapper json) { this.json=json; }
    public String filter(String encoded) {
        try {
            if(encoded.length()>512) throw new IllegalArgumentException();
            JsonNode cursor=json.readTree(Base64.getUrlDecoder().decode(encoded));
            String id=string(cursor.get("id")),time=string(cursor.get("created_at"));
            if(!uuid(id)||time==null||!time.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,6})?(Z|[+-]\\d{2}:\\d{2})")) throw new IllegalArgumentException();
            OffsetDateTime.parse(time);
            return "(created_at.lt."+time+",and(created_at.eq."+time+",id.lt."+id+"))";
        } catch(Exception e) { throw new ApiException(400,"Invalid notification cursor"); }
    }
    public String encode(JsonNode last) {
        String raw=json.writeValueAsString(object().set("id",last.get("id")).set("created_at",last.get("created_at")));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }
}
