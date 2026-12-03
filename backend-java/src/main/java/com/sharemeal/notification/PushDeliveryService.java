package com.sharemeal.notification;

import com.sharemeal.integration.supabase.SupabaseGateway;
import com.sharemeal.integration.expo.ExpoGateway;
import org.springframework.stereotype.Service;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.*;
import static com.sharemeal.common.validation.Values.*;

@Service
public class PushDeliveryService {
    private final SupabaseGateway db;
    private final ExpoGateway expo;
    public PushDeliveryService(SupabaseGateway db,ExpoGateway expo) { this.db=db; this.expo=expo; }
    public void forDonation(String id) { if(id!=null) safely("donation_id",id); }
    public void forUser(String id) { safely("user_id",id); }
    private void safely(String column,String id) {
        try { deliver(column,id); }
        catch(Exception e) { LoggerFactory.getLogger(getClass()).warn("push_delivery_failed type={} inbox_preserved=true",e.getClass().getSimpleName()); }
    }
    private record Queued(JsonNode notification,String token) { }
    public void deliver(String column,String id) {
        if(!Set.of("donation_id","user_id").contains(column)||id==null) throw new IllegalArgumentException("A delivery scope is required");
        db.patch("notifications",query("push_status","eq.sending","push_updated_at","lt."+iso(Instant.now().minusSeconds(300)),column,"eq."+id),object().put("push_status","failed"),false);
        JsonNode rows=db.select("notifications",query("select","id,user_id,title,message,donation_id,push_attempts,app_users(expo_push_token)",
            "push_status","in.(pending,failed)","push_attempts","lt.3","order","created_at.asc","limit","100",column,"eq."+id));
        List<Queued> queue=new ArrayList<>();
        if(rows!=null && rows.isArray()) for(JsonNode n:rows) {
            String token=string(n.path("app_users").get("expo_push_token"));
            JsonNode claimed=SupabaseGateway.maybeSingle(db.patch("notifications",query("id","eq."+string(n.get("id")),"push_status","in.(pending,failed)",
                "push_attempts","eq."+n.path("push_attempts").asInt(),"select","id"),object().put("push_status","sending").put("push_token",token)
                .put("push_attempts",n.path("push_attempts").asInt()+1).put("push_updated_at",iso(Instant.now())),true));
            if(claimed==null) continue;
            if(!pushToken(token)) { update(string(n.get("id")),object().put("push_status","skipped").putNull("push_error")); continue; }
            queue.add(new Queued(n,token));
        }
        if(queue.isEmpty()) return;
        var messages=object().arrayNode();
        for(var item:queue) {
            var n=item.notification();
            var message=object().put("to",item.token()).put("sound","default").put("channelId","share-meal")
                .put("title",string(n.get("title"))).put("body",string(n.get("message")));
            message.set("data",object().put("route","/notifications").put("notificationId",string(n.get("id"))).put("donationId",string(n.get("donation_id"))));
            messages.add(message);
        }
        try {
            JsonNode result=expo.send(messages),tickets=result==null?null:result.get("data");
            if(tickets==null||!tickets.isArray()||tickets.size()!=queue.size()) throw new IllegalStateException("Expo Push API returned an incomplete result");
            for(int i=0;i<queue.size();i++) {
                var item=queue.get(i); var n=item.notification(); var ticket=tickets.get(i);
                if("ok".equals(ticket.path("status").asString(""))) {
                    update(string(n.get("id")),object().put("push_status","sent").put("push_ticket_id",string(ticket.get("id"))).putNull("push_error"));
                } else {
                    String error=ticket.path("details").path("error").asString(ticket.path("message").asString("Push rejected"));
                    update(string(n.get("id")),object().put("push_status","failed").put("push_error",error));
                    if("DeviceNotRegistered".equals(ticket.path("details").path("error").asString(""))) {
                        db.patch("app_users",query("id","eq."+string(n.get("user_id")),"expo_push_token","eq."+item.token()),object().putNull("expo_push_token"),false);
                    }
                }
            }
        } catch(Exception e) {
            // Persist bounded, secret-safe diagnostics; HTTP client exception messages may contain credentials or tokens.
            String message=e instanceof IllegalStateException?e.getMessage():"Expo Push API request failed";
            RuntimeException failure=e instanceof RuntimeException re?re:new IllegalStateException("Expo Push API request failed");
            for(var item:queue) {
                try { update(string(item.notification().get("id")),object().put("push_status","failed").put("push_error",message)); }
                catch(Exception persistence) { failure.addSuppressed(persistence); }
            }
            throw failure;
        }
    }
    private void update(String id,ObjectNode patch) {
        patch.put("push_updated_at",iso(Instant.now())); db.patch("notifications",query("id","eq."+id),patch,false);
    }
}
