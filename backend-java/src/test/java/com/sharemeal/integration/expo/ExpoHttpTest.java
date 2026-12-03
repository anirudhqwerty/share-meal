package com.sharemeal.integration.expo;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.http.*;
import tools.jackson.databind.ObjectMapper;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.junit.jupiter.api.Assertions.*;

class ExpoHttpTest {
    @Test void sendsOnlyExpoPayloadToFixedHostWithoutSupabaseCredentials() {
        var builder=RestClient.builder(); var server=MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://exp.host/--/api/v2/push/send")).andExpect(method(HttpMethod.POST))
            .andExpect(headerDoesNotExist("apikey")).andExpect(headerDoesNotExist("Authorization"))
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andRespond(withSuccess("{\"data\":[{\"status\":\"ok\",\"id\":\"ticket\"}]}",MediaType.APPLICATION_JSON));
        var result=new ExpoGateway(builder.build()).send(new ObjectMapper().readTree("[{\"to\":\"ExpoPushToken[device]\"}]"));
        assertEquals("ticket",result.path("data").get(0).path("id").asString()); server.verify();
    }
    @Test void httpFailureRetainsStatusWithoutLeakingRequest() {
        var builder=RestClient.builder(); var server=MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://exp.host/--/api/v2/push/send")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        var e=assertThrows(IllegalStateException.class,()->new ExpoGateway(builder.build()).send(new ObjectMapper().createArrayNode()));
        assertEquals("Expo Push API HTTP 429",e.getMessage()); server.verify();
    }
}
