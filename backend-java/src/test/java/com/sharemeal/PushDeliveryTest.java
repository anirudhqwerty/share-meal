package com.sharemeal;

import com.sharemeal.integration.supabase.SupabaseGateway;
import com.sharemeal.integration.expo.ExpoGateway;
import com.sharemeal.notification.PushDeliveryService;
import org.junit.jupiter.api.*;
import tools.jackson.databind.*;
import tools.jackson.databind.node.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static com.sharemeal.common.validation.Values.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class PushDeliveryTest {
    final ObjectMapper json=new ObjectMapper();
    SupabaseGateway db;
    ExpoGateway expo;
    PushDeliveryService service;
    List<ObjectNode> rows;
    Map<String,String> tokens;
    final String token="ExpoPushToken[original-device]";
    @BeforeEach void setup() {
        db=mock(SupabaseGateway.class); expo=mock(ExpoGateway.class); service=new PushDeliveryService(db,expo);
        rows=new ArrayList<>(); tokens=new HashMap<>(); tokens.put("user-one",token);
        rows.add(object().put("id","notice-one").put("user_id","user-one").put("donation_id","food-one").put("title","Pickup approved")
            .put("message","Collect food.").put("push_status","pending").put("push_attempts",0).put("created_at",iso(Instant.now())));
        when(db.select(anyString(),anyMap())).thenAnswer(call->{
            synchronized(rows) {
                Map<String,String> q=call.getArgument(1);
                assertEquals("100",q.get("limit")); assertEquals("lt.3",q.get("push_attempts")); assertEquals("created_at.asc",q.get("order"));
                var result=json.createArrayNode();
                for(var row:rows) if(matches(row,q)&&result.size()<100) result.add(row.deepCopy().set("app_users",object().put("expo_push_token",tokens.get(string(row.get("user_id"))))));
                return result;
            }
        });
        when(db.patch(anyString(),anyMap(),any(),anyBoolean())).thenAnswer(call->{
            synchronized(rows) {
                String table=call.getArgument(0); Map<String,String> q=call.getArgument(1); ObjectNode patch=call.getArgument(2);
                var result=json.createArrayNode();
                if(table.equals("app_users")) {
                    String user=q.get("id").substring(3),old=q.get("expo_push_token").substring(3);
                    if(Objects.equals(tokens.get(user),old)) tokens.put(user,null);
                } else for(var row:rows) if(matches(row,q)) { patch.properties().forEach(e->row.set(e.getKey(),e.getValue())); result.add(row.deepCopy()); }
                return result;
            }
        });
        when(expo.send(any())).thenAnswer(call->{ var tickets=json.createArrayNode(); for(var ignored:(JsonNode)call.getArgument(0)) tickets.add(object().put("status","ok").put("id","ticket-one")); return object().set("data",tickets); });
    }
    boolean matches(ObjectNode row,Map<String,String> q) {
        return q.entrySet().stream().allMatch(e->{
            String key=e.getKey(),filter=e.getValue();
            if(Set.of("select","order","limit").contains(key)) return true;
            JsonNode value=row.get(key);
            if(filter.startsWith("eq.")) return Objects.equals(string(value),filter.substring(3));
            if(filter.startsWith("in.(")) return Arrays.asList(filter.substring(4,filter.length()-1).split(",")).contains(string(value));
            if(filter.startsWith("lt.")) {
                if(value==null||value.isNull()) return false;
                if(value.isNumber()) return value.asDouble()<Double.parseDouble(filter.substring(3));
                return value.asString().compareTo(filter.substring(3))<0;
            }
            throw new AssertionError(filter);
        });
    }
    @Test void payloadAndAcceptedTicketAndNoResend() {
        service.deliver("donation_id","food-one");
        verify(expo).send(argThat(messages->{ var msg=messages.get(0); return "share-meal".equals(msg.path("channelId").asString())
            &&"default".equals(msg.path("sound").asString())&&"/notifications".equals(msg.path("data").path("route").asString())
            &&"notice-one".equals(msg.path("data").path("notificationId").asString())&&"food-one".equals(msg.path("data").path("donationId").asString()); }));
        assertEquals("sent",rows.getFirst().path("push_status").asString()); assertEquals("ticket-one",rows.getFirst().path("push_ticket_id").asString());
        service.deliver("donation_id","food-one"); verify(expo,times(1)).send(any());
    }
    @Test void absentAndInvalidTokensSkipWithoutLosingInbox() {
        for(String invalid:new String[]{null,"invalid"}) {
            tokens.put("user-one",invalid); rows.getFirst().put("push_status","pending");
            service.deliver("user_id","user-one"); assertEquals("skipped",rows.getFirst().path("push_status").asString());
            assertEquals("Collect food.",rows.getFirst().path("message").asString());
        }
        verifyNoInteractions(expo);
    }
    @Test void deviceNotRegisteredClearsOnlyMatchingToken() {
        doReturn(json.readTree("{\"data\":[{\"status\":\"error\",\"details\":{\"error\":\"DeviceNotRegistered\"}}]}")).when(expo).send(any());
        service.deliver("user_id","user-one"); assertNull(tokens.get("user-one"));
        assertEquals("failed",rows.getFirst().path("push_status").asString());
        assertEquals("DeviceNotRegistered",rows.getFirst().path("push_error").asString());
    }
    @Test void rejectedOldTokenCannotClearRotatedToken() {
        doAnswer(call->{ tokens.put("user-one","ExpoPushToken[replacement]"); return json.readTree("{\"data\":[{\"status\":\"error\",\"details\":{\"error\":\"DeviceNotRegistered\"}}]}"); }).when(expo).send(any());
        service.deliver("user_id","user-one"); assertEquals("ExpoPushToken[replacement]",tokens.get("user-one"));
    }
    @Test void failureRetriesStopAtThreeAndSafeWrapperPreservesBusinessResponse() {
        doThrow(new IllegalStateException("Expo Push API HTTP 500")).when(expo).send(any());
        for(int i=0;i<3;i++) service.forUser("user-one");
        assertEquals(3,rows.getFirst().path("push_attempts").asInt()); assertEquals("failed",rows.getFirst().path("push_status").asString());
        service.forUser("user-one"); verify(expo,times(3)).send(any());
    }
    @Test void staleSendingRecoversButRecentSendingDoesNot() {
        rows.getFirst().put("push_status","sending").put("push_attempts",1).put("push_updated_at",iso(Instant.now().minusSeconds(600)));
        service.deliver("user_id","user-one"); assertEquals("sent",rows.getFirst().path("push_status").asString()); assertEquals(2,rows.getFirst().path("push_attempts").asInt());
        rows.getFirst().put("push_status","sending").put("push_updated_at",iso(Instant.now()));
        service.deliver("user_id","user-one"); verify(expo,times(1)).send(any());
    }
    @Test void failedClaimNeverSendsAndScopeCannotTouchOthers() {
        service.deliver("donation_id","other-food"); verifyNoInteractions(expo);
        doReturn(json.createArrayNode()).when(db).patch(eq("notifications"),argThat(q->q!=null&&q.containsKey("select")),any(),eq(true));
        service.deliver("user_id","user-one"); verifyNoInteractions(expo);
        assertEquals("pending",rows.getFirst().path("push_status").asString());
    }
    @Test void incompleteTicketsPersistFailure() {
        doReturn(json.readTree("{\"data\":[]}")).when(expo).send(any());
        assertThrows(IllegalStateException.class,()->service.deliver("user_id","user-one"));
        assertEquals("failed",rows.getFirst().path("push_status").asString());
        assertEquals("Expo Push API returned an incomplete result",rows.getFirst().path("push_error").asString());
    }
    @Test void batchNeverExceeds100() {
        for(int i=1;i<101;i++) rows.add(rows.getFirst().deepCopy().put("id","notice-"+i));
        service.deliver("donation_id","food-one"); verify(expo).send(argThat(messages->messages.size()==100));
        assertEquals(1,rows.stream().filter(n->"pending".equals(n.path("push_status").asString())).count());
    }
    @Test void competingDeliveriesClaimOnceWithStatusAndAttemptConditions() throws Exception {
        try(var executor=Executors.newFixedThreadPool(2)) {
            var first=executor.submit(()->service.deliver("user_id","user-one"));
            var second=executor.submit(()->service.deliver("user_id","user-one"));
            first.get(5,TimeUnit.SECONDS); second.get(5,TimeUnit.SECONDS);
        }
        verify(expo,times(1)).send(any()); assertEquals(1,rows.getFirst().path("push_attempts").asInt());
        verify(db,atLeastOnce()).patch(eq("notifications"),argThat(q->"eq.0".equals(q.get("push_attempts"))&&"in.(pending,failed)".equals(q.get("push_status"))),any(),eq(true));
    }
}
