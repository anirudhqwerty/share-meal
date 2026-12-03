package com.sharemeal;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real Java HTTP server and real RestClient against an isolated HTTP Supabase double. */
class HttpApiIntegrationTest {
    static HttpServer upstream;
    static ConfigurableApplicationContext app;
    static String base;
    static volatile boolean unavailable;
    static final String USER="10000000-0000-0000-0000-000000000001";
    static final String ID="30000000-0000-0000-0000-000000000001";
    static final List<String> securityErrors=Collections.synchronizedList(new ArrayList<>());
    static final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    static final ObjectMapper json=new ObjectMapper();
    @BeforeAll static void start() throws Exception {
        upstream=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        upstream.createContext("/",exchange->{
            String path=exchange.getRequestURI().getPath();
            String auth=exchange.getRequestHeaders().getFirst("Authorization");
            if(!path.startsWith("/auth/")&&!"Bearer isolated-test-key".equals(auth)) securityErrors.add("Privileged bearer changed");
            if(!"isolated-test-key".equals(exchange.getRequestHeaders().getFirst("apikey"))) securityErrors.add("Missing apikey");
            String actorRole="Bearer ngo-access".equals(auth)?"ngo":"donor";
            String requestBody=new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8);
            String data="[]"; int status=unavailable?503:200;
            if(path.equals("/auth/v1/user")) data="{\"id\":\""+USER+"\",\"email\":\"test@example.test\"}";
            else if(path.equals("/auth/v1/health")) data="{\"name\":\"GoTrue\"}";
            else if(path.equals("/rest/v1/app_users")) {
                // Role comes from DB, never from identity metadata. A test-only header switch isn't needed for wrapper tests.
                data="[{\"id\":\""+USER+"\",\"role\":\"donor\",\"email\":\"test@example.test\"}]";
            } else if(path.equals("/rest/v1/donors")) data="[{\"user_id\":\""+USER+"\",\"organization_name\":\"Kitchen\",\"latitude\":\"30.3\",\"longitude\":76.3,\"location\":null}]";
            else if(path.equals("/rest/v1/food_donations")) data="[{\"id\":\""+ID+"\",\"status\":\"available\",\"donors\":{\"organization_name\":\"Kitchen\"}}]";
            else if(path.equals("/rest/v1/rpc/create_food_donation")) data="{\"id\":\""+ID+"\",\"image_path\":null}";
            else if(path.equals("/rest/v1/rpc/change_food_workflow")) data="{\"success\":true,\"donation_id\":\""+ID+"\",\"pickup\":{\"id\":\""+ID+"\",\"status\":\"completed\",\"completed_at\":null}}";
            else if(path.equals("/rest/v1/notifications")&&exchange.getRequestMethod().equals("PATCH")&&requestBody.contains("is_read")) data="[{\"id\":\""+ID+"\"}]";
            byte[] bytes=data.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json"); exchange.sendResponseHeaders(status,bytes.length);
            exchange.getResponseBody().write(bytes); exchange.close();
        });
        upstream.start();
        app=new SpringApplicationBuilder(ShareMealApplication.class).run("--server.port=0","--spring.profiles.active=dev",
            "--supabase.url=http://127.0.0.1:"+upstream.getAddress().getPort(),"--supabase.service-key=isolated-test-key");
        base="http://127.0.0.1:"+app.getEnvironment().getProperty("local.server.port");
    }
    @AfterAll static void stop() { if(app!=null) app.close(); if(upstream!=null) upstream.stop(0); }
    HttpResponse<String> call(String method,String path,String body) throws Exception {
        var request=HttpRequest.newBuilder(URI.create(base+path)).header("Authorization","Bearer donor-access").header("Content-Type","application/json").timeout(Duration.ofSeconds(15));
        return http.send(request.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
    }
    @Test void realHttpProfileBodylessMutationAndReadiness() throws Exception {
        var profile=call("GET","/api/auth/me",null); assertEquals(200,profile.statusCode());
        assertTrue(json.readTree(profile.body()).path("registrationComplete").asBoolean());
        assertEquals("30.3",json.readTree(profile.body()).path("profile").path("latitude").asString());
        assertEquals(200,call("PATCH","/api/pickups/"+ID+"/complete",null).statusCode());
        assertEquals(200,call("GET","/actuator/health/readiness",null).statusCode()); assertTrue(securityErrors.isEmpty(),securityErrors.toString());
    }
    @Test void dependencyOutageLeavesHealthAndLivenessUp() throws Exception {
        unavailable=true;
        try {
            assertEquals(503,call("GET","/actuator/health/readiness",null).statusCode());
            assertEquals(200,call("GET","/actuator/health/liveness",null).statusCode());
            assertEquals(200,call("GET","/api/health",null).statusCode());
            assertEquals(503,call("GET","/api/auth/me",null).statusCode());
        } finally { unavailable=false; }
    }
    @Test void swaggerContainsAll19OperationsAndTypedRequestFields() throws Exception {
        var response=call("GET","/v3/api-docs",null); assertEquals(200,response.statusCode(),response.body());
        var spec=json.readTree(response.body()); int count=0;
        for(var path:spec.path("paths").properties()) if(path.getKey().startsWith("/api/")) count+=path.getValue().size();
        assertEquals(19,count);
        assertTrue(response.body().contains("organizationData")); assertTrue(response.body().contains("supabaseBearer"));
    }
    @Test void chunkedOversizedJsonAndMalformedBodiesAreJsonErrors() throws Exception {
        assertEquals(400,call("PATCH","/api/pickups/"+ID+"/complete","{").statusCode());
        byte[] bytes=("{\"x\":\""+"a".repeat(10*1024*1024)+"\"}").getBytes(StandardCharsets.UTF_8);
        var req=HttpRequest.newBuilder(URI.create(base+"/api/donations")).header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofInputStream(()->new java.io.ByteArrayInputStream(bytes))).build();
        var response=http.send(req,HttpResponse.BodyHandlers.ofString()); assertEquals(413,response.statusCode());
        assertEquals("Request body is too large",json.readTree(response.body()).path("error").asString());
    }
    @Test void actualFrontendTransportAndDomainWrappersWorkWithoutEdits() throws Exception {
        Assumptions.assumeTrue(Files.exists(Path.of("../share-meal/node_modules/typescript")),"Frontend dependencies required for wrapper integration");
        var process=new ProcessBuilder("node","tests/frontend-contract.cjs",base).redirectErrorStream(true).start();
        boolean finished=process.waitFor(45,java.util.concurrent.TimeUnit.SECONDS);
        if(!finished) process.destroyForcibly();
        assertTrue(finished,"Frontend wrapper integration timed out");
        String output=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
        assertEquals(0,process.exitValue(),output); assertTrue(output.contains("Frontend wrappers passed"),output);
    }
}
