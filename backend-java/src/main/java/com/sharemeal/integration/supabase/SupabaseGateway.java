package com.sharemeal.integration.supabase;

import com.sharemeal.config.SupabaseProperties;
import com.sharemeal.common.validation.Values;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.http.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class SupabaseGateway {
    private final RestClient privileged;
    private final RestClient identity;
    private final String origin;
    private final ObjectMapper json;

    public SupabaseGateway(SupabaseProperties properties, ObjectMapper json) {
        this.json = json;
        origin = properties.url().replaceAll("/$", "");
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build());
        factory.setReadTimeout(Duration.ofSeconds(8));
        privileged = RestClient.builder().requestFactory(factory)
            .defaultHeader("apikey", properties.serviceKey())
            .defaultHeader("Authorization", "Bearer " + properties.serviceKey()).build();
        identity = RestClient.builder().requestFactory(factory)
            .defaultHeader("apikey", properties.serviceKey()).build();
    }
    private URI uri(String path, Map<String,String> query) {
        // Callers can supply only fixed relative paths, never an external URI.
        if (!path.matches("/(auth/v1/(user|health)|rest/v1/(rpc/)?[a-z_]+)")) throw new IllegalArgumentException("Invalid Supabase path");
        // Encode query values as variables so '+', nested projections and cursor punctuation survive intact.
        Map<String,String> variables = new LinkedHashMap<>();
        var encoded = UriComponentsBuilder.fromUriString(origin + path);
        int i = 0;
        for (var e : query.entrySet()) { String key = "q" + i++; encoded.queryParam(e.getKey(), "{" + key + "}"); variables.put(key,e.getValue()); }
        return encoded.encode().buildAndExpand(variables).toUri();
    }
    private JsonNode exchange(RestClient client, HttpMethod method, URI uri, JsonNode body, boolean representation, String token) {
        var request = client.method(method).uri(uri).accept(MediaType.APPLICATION_JSON);
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (representation) request.header("Prefer", "return=representation");
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).body(body);
        return request.exchange((req,res) -> {
            byte[] bytes = res.getBody().readAllBytes();
            JsonNode result = bytes.length == 0 ? json.nullNode() : json.readTree(bytes);
            if (!res.getStatusCode().is2xxSuccessful()) {
                throw new SupabaseException(res.getStatusCode().value(), result.path("code").asString(""),
                    result.path("message").asString(result.path("msg").asString("Supabase request failed")));
            }
            return result;
        });
    }
    public JsonNode verify(String accessToken) {
        return exchange(identity,HttpMethod.GET,uri("/auth/v1/user",Map.of()),null,false,accessToken);
    }
    public void authHealth() { exchange(identity,HttpMethod.GET,uri("/auth/v1/health",Map.of()),null,false,null); }
    public JsonNode select(String table, Map<String,String> query) {
        return exchange(privileged,HttpMethod.GET,uri("/rest/v1/"+table,query),null,false,null);
    }
    public JsonNode single(String table, Map<String,String> query) { return maybeSingle(select(table, query)); }
    public JsonNode patch(String table, Map<String,String> query, JsonNode body, boolean returning) {
        return exchange(privileged,HttpMethod.PATCH,uri("/rest/v1/"+table,query),body,returning,null);
    }
    public JsonNode rpc(String function, JsonNode body) {
        return exchange(privileged,HttpMethod.POST,uri("/rest/v1/rpc/"+function,Map.of()),body,false,null);
    }
    public JsonNode workflow(JsonNode args) {
        try { return rpc("change_food_workflow",args); } catch (SupabaseException e) { throw e.workflow(); }
    }
    public void expire() { rpc("expire_old_donations",Values.object()); }
    public static JsonNode maybeSingle(JsonNode rows) {
        if (rows == null || rows.isNull() || rows.isEmpty()) return null;
        if (!rows.isArray() || rows.size() != 1) throw new SupabaseException(406,"PGRST116","JSON object requested, multiple (or no) rows returned");
        return rows.get(0);
    }
}
