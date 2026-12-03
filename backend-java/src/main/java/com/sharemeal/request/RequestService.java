package com.sharemeal.request;

import com.sharemeal.common.exception.ApiException;
import com.sharemeal.integration.supabase.SupabaseGateway;
import com.sharemeal.notification.PushDeliveryService;
import com.sharemeal.security.Actor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import java.time.Instant;
import static com.sharemeal.common.validation.Values.*;

@Service
public class RequestService {
    private final SupabaseGateway db;
    private final PushDeliveryService push;
    public RequestService(SupabaseGateway db,PushDeliveryService push) { this.db=db; this.push=push; }
    public record Created(JsonNode request) { }
    public record Requests(JsonNode requests) { }
    public Created create(Actor actor,ObjectNode body) {
        actor.require("ngo"); String id=string(body.get("donation_id")); check(uuid(id),"A valid donation_id is required");
        JsonNode result=db.workflow(object().put("p_action","request").put("p_id",id).put("p_user_id",actor.id()));
        push.forDonation(id); return new Created(result.get("request"));
    }
    public Requests mine(Actor actor) {
        actor.require("ngo"); db.expire();
        try { return new Requests(db.select("pickup_requests",query("select","*,pickups(*),food_donations(food_type,quantity,address,expiry_time,status,image_path,latitude,longitude,donors(organization_name,address,latitude,longitude))","ngo_id","eq."+actor.id(),"order","request_time.desc"))); }
        catch(Exception e) { throw new ApiException(500,"Could not load your requests"); }
    }
    public JsonNode decide(Actor actor,String id,String action,ObjectNode body) {
        id(id,"request"); actor.require("donor"); JsonNode scheduled=body.get("scheduled_time"); Instant time=date(scheduled);
        check(!present(scheduled)||time!=null,"A valid scheduled time is required");
        JsonNode result=db.workflow(object().put("p_action",action).put("p_id",id).put("p_user_id",actor.id()).put("p_scheduled_time",time==null?null:iso(time)));
        push.forDonation(string(result.get("donation_id")));
        var response=object().put("success",true); if(truthy(result.get("pickup"))) response.set("pickup",result.get("pickup")); return response;
    }
}
