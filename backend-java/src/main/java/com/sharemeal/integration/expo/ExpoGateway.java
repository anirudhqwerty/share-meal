package com.sharemeal.integration.expo;

import org.springframework.stereotype.Component;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.time.Duration;

@Component
public class ExpoGateway {
    private final RestClient client;
    @org.springframework.beans.factory.annotation.Autowired
    public ExpoGateway() { this(createClient()); }
    ExpoGateway(RestClient client) { this.client=client; }
    private static RestClient createClient() {
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build());
        factory.setReadTimeout(Duration.ofSeconds(8));
        return RestClient.builder().requestFactory(factory).build();
    }
    public JsonNode send(JsonNode messages) {
        return client.post().uri("https://exp.host/--/api/v2/push/send").accept(MediaType.APPLICATION_JSON)
            .contentType(MediaType.APPLICATION_JSON).body(messages).retrieve()
            .onStatus(status->!status.is2xxSuccessful(),(req,res)->{ throw new IllegalStateException("Expo Push API HTTP "+res.getStatusCode().value()); })
            .body(JsonNode.class);
    }
}
