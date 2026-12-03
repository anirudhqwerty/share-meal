package com.sharemeal.pickup;

import com.sharemeal.common.exception.ApiException;
import com.sharemeal.integration.supabase.SupabaseGateway;
import com.sharemeal.notification.PushDeliveryService;
import com.sharemeal.security.Actor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import static com.sharemeal.common.validation.Values.*;

@Service
public class PickupService {
    private final SupabaseGateway db;
    private final PushDeliveryService push;
    public PickupService(SupabaseGateway db,PushDeliveryService push) { this.db=db; this.push=push; }
    public record Pickups(JsonNode pickups) { }
    public Pickups list(Actor actor) {
        if(!actor.registered()) throw new ApiException(403,"Complete your profile first");
        String owner="donor".equals(actor.role())?"pickup_requests.food_donations.donor_id":"pickup_requests.ngo_id";
        try { return new Pickups(db.select("pickups",query("select","*,pickup_requests!inner(ngo_id,donation_id,ngos(ngo_name),food_donations!inner(donor_id,food_type,quantity,expiry_time,donors(organization_name,address)))",owner,"eq."+actor.id(),"order","scheduled_time.asc"))); }
        catch(Exception e) { throw new ApiException(500,"Could not load your pickups"); }
    }
    public JsonNode change(Actor actor,String id,String action) {
        id(id,"pickup");
        JsonNode result=db.workflow(object().put("p_action",action).put("p_id",id).put("p_user_id",actor.id()));
        push.forDonation(string(result.get("donation_id"))); return result;
    }
}
