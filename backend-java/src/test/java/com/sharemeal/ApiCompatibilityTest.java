package com.sharemeal;

import com.sharemeal.integration.supabase.*;
import com.sharemeal.notification.PushDeliveryService;
import tools.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.web.servlet.*;
import org.springframework.http.HttpMethod;
import java.util.*;
import java.util.stream.Stream;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static com.sharemeal.common.validation.Values.*;

class ApiCompatibilityTest {
    static final String USER="10000000-0000-0000-0000-000000000001";
    static final String ID="30000000-0000-0000-0000-000000000001";
    static ConfigurableApplicationContext context;
    MockMvc mvc;
    ObjectMapper json;
    SupabaseGateway db;
    PushDeliveryService push;
    @TestConfiguration(proxyBeanMethods=false)
    static class Doubles {
        @Bean @Primary SupabaseGateway mockGateway() { return mock(SupabaseGateway.class); }
        @Bean @Primary PushDeliveryService mockPush() { return mock(PushDeliveryService.class); }
    }
    @BeforeAll static void startContext() {
        context=new SpringApplicationBuilder(ShareMealApplication.class,Doubles.class)
            .properties("SUPABASE_URL=http://127.0.0.1:1","SUPABASE_SERVICE_KEY=test-service-key").run("--server.port=0");
    }
    @AfterAll static void stopContext() { if(context!=null) context.close(); }
    String role;
    JsonNode node(String s) { return json.readTree(s); }
    @BeforeEach void setup() {
        json=context.getBean(ObjectMapper.class); db=context.getBean("mockGateway",SupabaseGateway.class); push=context.getBean("mockPush",PushDeliveryService.class);
        reset(db,push);
        mvc=MockMvcBuilders.webAppContextSetup((WebApplicationContext)context)
            .addFilters(context.getBean(com.sharemeal.config.RequestFilter.class))
            .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        role="donor";
        when(db.verify(anyString())).thenReturn(object().put("id",USER).put("email","owner@example.test"));
        when(db.single(eq("app_users"),anyMap())).thenAnswer(call->role==null?null:object().put("id",USER).put("role",role).put("email","owner@example.test"));
        when(db.single(eq("donors"),anyMap())).thenReturn(node("{\"organization_name\":\"Kitchen\",\"latitude\":\"30.30000000\",\"longitude\":76.3,\"location\":null}"));
        when(db.single(eq("ngos"),anyMap())).thenReturn(object().put("ngo_name","Community"));
        when(db.single(eq("food_donations"),anyMap())).thenReturn(object().put("id",ID).put("status","available").set("donors",node("{\"organization_name\":\"Kitchen\",\"address\":null,\"latitude\":30.3,\"longitude\":76.3}")));
        when(db.select(anyString(),anyMap())).thenReturn(json.createArrayNode());
        when(db.patch(anyString(),anyMap(),any(),anyBoolean())).thenReturn(json.createArrayNode().add(object().put("id",ID)));
        when(db.rpc(anyString(),any())).thenAnswer(call->switch((String)call.getArgument(0)) {
            case "create_food_donation" -> object().put("id",ID).put("image_path",(String)null);
            case "get_nearby_donations" -> json.createArrayNode();
            case "change_food_workflow" -> object().put("success",true).put("donation_id",ID)
                .set("request",object().put("id",ID)).set("pickup",object().put("id",ID).put("status","scheduled").putNull("completed_at"));
            default -> json.nullNode();
        });
        when(db.workflow(any())).thenCallRealMethod();
    }
    static Stream<Arguments> operations() {
        return Stream.of(
            Arguments.of("GET","/api/health","donor",null,200,"status"),
            Arguments.of("POST","/api/auth/register","donor","{\"role\":\"donor\",\"organizationData\":{\"organization_name\":\"Kitchen\",\"address\":\"Road\",\"latitude\":\"30.3\",\"longitude\":76.3}}",200,"userId"),
            Arguments.of("GET","/api/auth/me","donor",null,200,"registrationComplete"),
            Arguments.of("PATCH","/api/auth/preferences","ngo","{\"notification_radius_km\":5}",200,"profile"),
            Arguments.of("PATCH","/api/auth/push-token","donor","{\"expo_push_token\":null}",200,"success"),
            Arguments.of("POST","/api/donations","donor","{\"food_type\":\" Rice \",\"quantity\":\"10 portions\",\"latitude\":\"30.3\",\"longitude\":76.3,\"expiry_time\":\"2099-01-01T00:00:00Z\"}",201,"donation"),
            Arguments.of("GET","/api/donations","donor",null,200,"donations"),
            Arguments.of("GET","/api/donations/"+ID,"donor",null,200,"requests"),
            Arguments.of("PATCH","/api/donations/"+ID+"/expire","donor",null,200,"success"),
            Arguments.of("POST","/api/requests","ngo","{\"donation_id\":\""+ID+"\"}",201,"request"),
            Arguments.of("GET","/api/requests/mine","ngo",null,200,"requests"),
            Arguments.of("PATCH","/api/requests/"+ID+"/approve","donor",null,200,"pickup"),
            Arguments.of("PATCH","/api/requests/"+ID+"/reject","donor",null,200,"success"),
            Arguments.of("GET","/api/pickups","ngo",null,200,"pickups"),
            Arguments.of("PATCH","/api/pickups/"+ID+"/complete","ngo",null,200,"donation_id"),
            Arguments.of("PATCH","/api/pickups/"+ID+"/cancel","donor",null,200,"pickup"),
            Arguments.of("GET","/api/notifications","ngo",null,200,"nextCursor"),
            Arguments.of("PATCH","/api/notifications/"+ID+"/read","donor",null,200,"success"),
            Arguments.of("PATCH","/api/notifications/read-all","ngo",null,200,"success"));
    }
    @ParameterizedTest @MethodSource("operations")
    void allNineteenOperations(String method,String path,String actorRole,String body,int status,String field) throws Exception {
        role=actorRole;
        var req=request(HttpMethod.valueOf(method),path).header("Authorization","Bearer valid").contentType("application/json");
        if(body!=null) req.content(body);
        var result=mvc.perform(req).andExpect(status().is(status)).andReturn();
        assertTrue(node(result.getResponse().getContentAsString()).has(field));
        assertNotNull(result.getResponse().getHeader("X-Request-ID"));
    }
    @ParameterizedTest @ValueSource(strings={"", "Basic valid", "Bearer", "Bearer one two", " Bearer valid"})
    void strictBearer(String header) throws Exception {
        mvc.perform(get("/api/donations").header("Authorization",header)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("Access token required"));
        verifyNoInteractions(db);
    }
    @Test void rejectedAndUnavailableIdentityAreDistinct() throws Exception {
        doThrow(new SupabaseException(401,"bad_jwt","Rejected")).when(db).verify(anyString());
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer bad")).andExpect(status().isUnauthorized());
        doThrow(new SupabaseException(503,"","Unavailable")).when(db).verify(anyString());
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer valid")).andExpect(status().isServiceUnavailable());
    }
    @Test void profileLookupFailureIs503() throws Exception {
        when(db.single(eq("app_users"),anyMap())).thenThrow(new SupabaseException(500,"","db error"));
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer valid")).andExpect(status().isServiceUnavailable());
    }
    @Test void unregisteredIdentityCanLoadAndRegisterButCannotDonate() throws Exception {
        role=null;
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer valid")).andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("Profile not created yet"));
        mvc.perform(post("/api/donations").header("Authorization","Bearer valid")).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/register").header("Authorization","Bearer valid").contentType("application/json").content("{\"role\":\"donor\",\"organizationData\":{\"organization_name\":\"Kitchen\",\"address\":\"Road\",\"latitude\":0,\"longitude\":0}}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.userId").value(USER));
    }
    @Test void registeredRolesAreImmutable() throws Exception {
        mvc.perform(post("/api/auth/register").header("Authorization","Bearer valid").contentType("application/json").content("{\"role\":\"ngo\",\"organizationData\":{}}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("An account cannot change its registered role"));
        verify(db,never()).rpc(eq("register_food_profile"),any());
    }
    @ParameterizedTest @ValueSource(strings={"{","null","[]","true","42","\"text\"","{} {}"})
    void invalidJsonAndNonObjects(String body) throws Exception {
        mvc.perform(patch("/api/pickups/"+ID+"/cancel").header("Authorization","Bearer valid").contentType("application/json").content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(db);
    }
    @Test void oversizedJsonIs413BeforeAuth() throws Exception {
        mvc.perform(post("/api/donations").contentType("application/json").content("{\"x\":\""+"a".repeat(10*1024*1024)+"\"}"))
            .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.error").value("Request body is too large"));
    }
    @ParameterizedTest @ValueSource(strings={"null","\"\"","\" \"","false","[]","{}"})
    void invalidCoordinatesCannotCoerceToZero(String value) throws Exception {
        mvc.perform(post("/api/donations").header("Authorization","Bearer valid").contentType("application/json").content("{\"food_type\":\"Rice\",\"quantity\":\"10\",\"latitude\":"+value+",\"longitude\":76,\"expiry_time\":\"2099-01-01T00:00:00Z\"}"))
            .andExpect(status().isBadRequest());
        verify(db,never()).rpc(eq("create_food_donation"),any());
    }
    @Test void invalidIdsAndRoleAndScheduleRejectBeforeWorkflow() throws Exception {
        mvc.perform(get("/api/donations/invalid").header("Authorization","Bearer valid")).andExpect(status().isBadRequest());
        mvc.perform(patch("/api/requests/invalid/approve").header("Authorization","Bearer valid")).andExpect(status().isBadRequest());
        role="ngo";
        mvc.perform(patch("/api/requests/"+ID+"/approve").header("Authorization","Bearer valid")).andExpect(status().isForbidden());
        role="donor";
        mvc.perform(patch("/api/requests/"+ID+"/approve").header("Authorization","Bearer valid").contentType("application/json").content("{\"scheduled_time\":\"invalid\"}"))
            .andExpect(status().isBadRequest());
        verify(db,never()).workflow(any());
    }
    @ParameterizedTest @CsvSource({"P0002,404","42501,403","23505,409","23514,409","22023,400","XX000,500"})
    void sqlstateErrors(String code,int status) throws Exception {
        doThrow(new SupabaseException(400,code,"Workflow rejected")).when(db).rpc(eq("change_food_workflow"),any());
        mvc.perform(patch("/api/pickups/"+ID+"/cancel").header("Authorization","Bearer valid")).andExpect(status().is(status))
            .andExpect(jsonPath("$.error").value(status==500?"Could not save this change. Please try again.":"Workflow rejected"));
    }
    @Test void actorComesFromAuthAndResponseOmitsWorkflowContext() throws Exception {
        role="ngo";
        mvc.perform(patch("/api/pickups/"+ID+"/complete").header("Authorization","Bearer valid").contentType("application/json").content("{\"userId\":\"attacker\"}"))
            .andExpect(status().isOk());
        verify(db).rpc(eq("change_food_workflow"),argThat(a->USER.equals(a.path("p_user_id").asString())));
        mvc.perform(post("/api/requests").header("Authorization","Bearer valid").contentType("application/json").content("{\"donation_id\":\""+ID+"\"}"))
            .andExpect(status().isCreated()).andExpect(content().json("{\"request\":{\"id\":\""+ID+"\"}}",org.springframework.test.json.JsonCompareMode.STRICT));
    }
    @Test void nearbyUsesRpcDefaultsAndFiltersExpiredRows() throws Exception {
        role="ngo";
        doReturn(node("[{\"id\":\"active\",\"expiry_time\":\"2099-01-01T00:00:00Z\",\"distance_km\":0.5},{\"id\":\"expired\",\"expiry_time\":\"2000-01-01T00:00:00Z\"}]")).when(db).rpc(eq("get_nearby_donations"),any());
        mvc.perform(get("/api/donations?lat=30&lng=76").header("Authorization","Bearer valid")).andExpect(status().isOk()).andExpect(jsonPath("$.donations.length()").value(1)).andExpect(jsonPath("$.donations[0].distance_km").value(0.5));
        verify(db).rpc(eq("get_nearby_donations"),argThat(a->a.path("p_radius_km").asDouble()==5));
        verify(db).expire();
    }
    @Test void donorsAndNgosHaveScopedQueriesAndNestedProjections() throws Exception {
        mvc.perform(get("/api/donations/"+ID).header("Authorization","Bearer valid")).andExpect(status().isOk()).andExpect(jsonPath("$.donation.donors.organization_name").value("Kitchen"));
        verify(db).single(eq("food_donations"),argThat(q->("eq."+USER).equals(q.get("donor_id"))));
        role="ngo";
        mvc.perform(get("/api/donations/"+ID).header("Authorization","Bearer valid")).andExpect(status().isOk());
        verify(db).select(eq("pickup_requests"),argThat(q->("eq."+USER).equals(q.get("ngo_id"))&&!q.get("select").contains("ngos(")));
        mvc.perform(get("/api/pickups").header("Authorization","Bearer valid")).andExpect(status().isOk());
        verify(db).select(eq("pickups"),argThat(q->("eq."+USER).equals(q.get("pickup_requests.ngo_id"))&&q.get("select").contains("!inner")));
    }
    @Test void closedDonationRequiresOwnRequestAndNoRadiusGate() throws Exception {
        role="ngo";
        when(db.single(eq("food_donations"),anyMap())).thenReturn(object().put("id",ID).put("status","claimed"));
        mvc.perform(get("/api/donations/"+ID).header("Authorization","Bearer valid")).andExpect(status().isNotFound());
        when(db.single(eq("pickup_requests"),anyMap())).thenReturn(object().put("id",ID));
        mvc.perform(get("/api/donations/"+ID).header("Authorization","Bearer valid")).andExpect(status().isOk());
    }
    @Test void notificationPaginationRetainsMicrosecondsAndNeverProjectsDeliveryFields() throws Exception {
        var rows=json.createArrayNode();
        for(int i=0;i<50;i++) rows.add(object().put("id",ID).put("created_at","2026-11-20T10:20:30.123456+00:00"));
        when(db.select(eq("notifications"),anyMap())).thenReturn(rows);
        var response=mvc.perform(get("/api/notifications").header("Authorization","Bearer valid")).andExpect(status().isOk()).andReturn();
        String cursor=node(response.getResponse().getContentAsString()).get("nextCursor").asString();
        assertTrue(new String(Base64.getUrlDecoder().decode(cursor),java.nio.charset.StandardCharsets.UTF_8).contains(".123456+00:00"));
        mvc.perform(get("/api/notifications").param("cursor",cursor).header("Authorization","Bearer valid")).andExpect(status().isOk());
        verify(db,atLeastOnce()).select(eq("notifications"),argThat(q->"id,title,message,is_read,created_at,donation_id,request_id".equals(q.get("select"))&&"created_at.desc,id.desc".equals(q.get("order"))&&("eq."+USER).equals(q.get("user_id"))));
        verify(db).select(eq("notifications"),argThat(q->q.containsKey("or")&&q.get("or").contains(".123456+00:00")));
    }
    @Test void inboxReadIsOwnedAndMissingIs404() throws Exception {
        when(db.patch(eq("notifications"),anyMap(),any(),eq(true))).thenReturn(json.createArrayNode());
        mvc.perform(patch("/api/notifications/"+ID+"/read").header("Authorization","Bearer valid")).andExpect(status().isNotFound());
        verify(db).patch(eq("notifications"),argThat(q->("eq."+USER).equals(q.get("user_id"))&&("eq."+ID).equals(q.get("id"))),any(),eq(true));
    }
    @ParameterizedTest @ValueSource(strings={"0","101","1.5","null","\"5\"","false"})
    void radiusPreferencesRequireNumericInteger(String value) throws Exception {
        role="ngo";
        mvc.perform(patch("/api/auth/preferences").header("Authorization","Bearer valid").contentType("application/json").content("{\"notification_radius_km\":"+value+"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("Radius must be a whole number from 1 to 100 km"));
    }
    @ParameterizedTest @ValueSource(strings={"{}","{\"expo_push_token\":false}","{\"expo_push_token\":\"invalid\"}"})
    void missingAndInvalidPushTokensAre400(String body) throws Exception {
        mvc.perform(patch("/api/auth/push-token").header("Authorization","Bearer valid").contentType("application/json").content(body))
            .andExpect(status().isBadRequest());
    }
    @Test void ngoRegistrationNormalizesGeoRadiusAndUsesVerifiedEmail() throws Exception {
        role=null;
        mvc.perform(post("/api/auth/register").header("Authorization","Bearer valid").contentType("application/json").content("{\"role\":\"ngo\",\"email\":\"attacker@example.test\",\"organizationData\":{\"ngo_name\":\"Community\",\"registration_number\":\"R-1\",\"address\":\"Road\",\"latitude\":\"30.3\",\"longitude\":\"76.3\",\"notification_radius_km\":\"10\"}}"))
            .andExpect(status().isOk());
        verify(db).rpc(eq("register_food_profile"),argThat(args->"owner@example.test".equals(args.path("p_email").asString())
            &&args.path("p_profile").path("notification_radius_km").asInt()==10&&args.path("p_profile").path("latitude").isNumber()));
    }
    @Test void createTrimsFieldsAndPreservesOptionalNullAndNumericCoordinates() throws Exception {
        mvc.perform(post("/api/donations").header("Authorization","Bearer valid").contentType("application/json").content("{\"food_type\":\" Rice \",\"quantity\":\" 10 portions \",\"latitude\":\"30.3\",\"longitude\":76.3,\"address\":null,\"expiry_time\":\"2099-01-01T05:30:00+05:30\"}"))
            .andExpect(status().isCreated());
        verify(db).rpc(eq("create_food_donation"),argThat(args->{var d=args.path("p_donation");return "Rice".equals(d.path("food_type").asString())
            &&d.has("address")&&d.path("address").isNull()&&!d.has("image_path")&&"2099-01-01T00:00:00.000Z".equals(d.path("expiry_time").asString());}));
    }
    @Test void correlationIdsAreBoundedAndNoSessionCookieIsIssued() throws Exception {
        mvc.perform(get("/api/health").header("X-Request-ID","trace-123")).andExpect(status().isOk())
            .andExpect(header().string("X-Request-ID","trace-123")).andExpect(header().doesNotExist("Set-Cookie"));
        var result=mvc.perform(get("/api/health").header("X-Request-ID","x".repeat(100))).andExpect(status().isOk()).andReturn();
        assertEquals(36,result.getResponse().getHeader("X-Request-ID").length());
    }
    @ParameterizedTest @ValueSource(strings={"bad","e30","bnVsbA","W10"})
    void badCursorIs400(String cursor) throws Exception {
        mvc.perform(get("/api/notifications").param("cursor",cursor).header("Authorization","Bearer valid")).andExpect(status().isBadRequest());
    }
    @Test void publicHealth404CorsAndLiveness() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ok"));
        mvc.perform(get("/missing")).andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("Route not found"));
        mvc.perform(options("/api/donations").header("Origin","https://web.example.test").header("Access-Control-Request-Method","POST").header("Access-Control-Request-Headers","authorization,content-type"))
            .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","*"));
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/env")).andExpect(status().isNotFound());
        verifyNoInteractions(db);
    }
}
