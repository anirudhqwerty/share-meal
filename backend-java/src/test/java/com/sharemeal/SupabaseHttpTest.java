package com.sharemeal;

import com.sharemeal.config.SupabaseProperties;
import com.sharemeal.integration.supabase.*;
import com.sun.net.httpserver.*;
import org.junit.jupiter.api.*;
import tools.jackson.databind.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static com.sharemeal.common.validation.Values.*;
import static org.junit.jupiter.api.Assertions.*;

class SupabaseHttpTest {
    HttpServer server;
    SupabaseGateway db;
    List<Captured> requests;
    int status;
    String response;
    record Captured(String method,String path,String query,String auth,String key,String prefer,String body) { }
    @BeforeEach void start() throws Exception {
        requests=Collections.synchronizedList(new ArrayList<>()); status=200; response="[]";
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{
            requests.add(new Captured(exchange.getRequestMethod(),exchange.getRequestURI().getPath(),exchange.getRequestURI().getRawQuery(),exchange.getRequestHeaders().getFirst("Authorization"),exchange.getRequestHeaders().getFirst("apikey"),exchange.getRequestHeaders().getFirst("Prefer"),new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8)));
            byte[] bytes=response.getBytes(StandardCharsets.UTF_8); exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(status,bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
        });
        server.start(); db=new SupabaseGateway(new SupabaseProperties("http://127.0.0.1:"+server.getAddress().getPort(),"private-service"),new ObjectMapper());
    }
    @AfterEach void stop() { server.stop(0); }
    @Test void identityUsesUserBearerAndDatabaseAlwaysRetainsServiceBearer() {
        response="{\"id\":\"verified\"}"; db.verify("user-access");
        response="[]"; db.select("app_users",query("select","role","id","eq.verified"));
        assertEquals("Bearer user-access",requests.getFirst().auth());
        assertEquals("private-service",requests.getFirst().key());
        assertEquals("Bearer private-service",requests.get(1).auth());
        assertEquals("/auth/v1/user",requests.getFirst().path());
    }
    @Test void nestedProjectionAndMicrosecondOffsetAreEncodedWithoutLosingPlus() {
        String projection="*,pickup_requests!inner(ngo_id,food_donations!inner(donor_id))";
        String filter="(created_at.lt.2026-12-01T00:00:00.123456+05:30,and(id.lt.abc))";
        db.select("pickups",query("select",projection,"or",filter,"pickup_requests.ngo_id","eq.user"));
        String raw=requests.getFirst().query(); assertTrue(raw.contains("%2B05%3A30"));
        String decoded=URLDecoder.decode(raw,StandardCharsets.UTF_8); assertTrue(decoded.contains(projection)); assertTrue(decoded.contains(filter));
    }
    @Test void patchAsksForRepresentationAndZeroRowsMeansAbsent() {
        assertNull(SupabaseGateway.maybeSingle(db.patch("notifications",query("id","eq.one","select","id"),object().put("is_read",true),true)));
        assertEquals("return=representation",requests.getFirst().prefer()); assertEquals("PATCH",requests.getFirst().method());
        assertEquals("{\"is_read\":true}",requests.getFirst().body());
    }
    @Test void rpcKeepsSqlstateAndMessage() {
        status=400; response="{\"code\":\"23505\",\"message\":\"Duplicate request\",\"details\":null,\"hint\":null}";
        var e=assertThrows(SupabaseException.class,()->db.rpc("change_food_workflow",object().put("p_action","request")));
        assertEquals("23505",e.code()); assertEquals(409,e.workflow().status()); assertEquals("Duplicate request",e.workflow().getMessage());
        assertEquals("/rest/v1/rpc/change_food_workflow",requests.getFirst().path());
    }
    @Test void redirectsNeverForwardPrivilegedCredentials() {
        server.removeContext("/"); server.createContext("/",e->{ e.getResponseHeaders().set("Location","http://127.0.0.1:1/steal"); e.sendResponseHeaders(302,-1); e.close(); });
        assertThrows(SupabaseException.class,()->db.select("app_users",Map.of()));
    }
    @Test void externalAndTraversalPathsAreRejectedBeforeHttp() {
        assertThrows(IllegalArgumentException.class,()->db.select("https://evil.test",Map.of()));
        assertThrows(IllegalArgumentException.class,()->db.rpc("../../auth",object()));
        assertTrue(requests.isEmpty());
    }
    @Test void malformedUpstreamIsFailureAndManyRowsCannotMasqueradeAsSingle() {
        response="not-json"; assertThrows(Exception.class,()->db.select("app_users",Map.of()));
        assertThrows(SupabaseException.class,()->SupabaseGateway.maybeSingle(new ObjectMapper().readTree("[{\"id\":1},{\"id\":2}]")));
    }
}
