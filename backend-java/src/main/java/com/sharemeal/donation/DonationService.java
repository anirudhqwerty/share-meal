package com.sharemeal.donation;

import com.sharemeal.common.exception.ApiException;
import com.sharemeal.integration.supabase.*;
import com.sharemeal.notification.PushDeliveryService;
import com.sharemeal.security.Actor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import java.time.Instant;
import static com.sharemeal.common.validation.Values.*;

@Service
public class DonationService {
    private final SupabaseGateway db;
    private final PushDeliveryService push;
    public DonationService(SupabaseGateway db,PushDeliveryService push) { this.db=db; this.push=push; }
    public record Donation(JsonNode donation) { }
    public record Donations(JsonNode donations) { }
    public record Detail(JsonNode donation,JsonNode requests) { }

    public Donation create(Actor actor,ObjectNode body) {
        actor.require("donor");
        JsonNode address=body.get("address"),image=body.get("image_path");
        Instant expiry=date(body.get("expiry_time"));
        check(text(body.get("food_type"),500)&&text(body.get("quantity"),100)
            && coordinate(body.get("latitude"),90)&&coordinate(body.get("longitude"),180)
            && (!present(address)||(address.isString()&&address.asString().length()<=2000))
            && (!truthy(image)||(image.isString()&&image.asString().length()<=2048&&image.asString().matches("(?is)^https?://.*")))
            && expiry!=null&&expiry.isAfter(Instant.now()),"Missing required fields");
        var donation=object().put("food_type",body.get("food_type").asString().trim()).put("quantity",body.get("quantity").asString().trim())
            .put("latitude",number(body.get("latitude"))).put("longitude",number(body.get("longitude"))).put("expiry_time",iso(expiry));
        if(body.has("address")) donation.set("address",address);
        if(body.has("image_path")) donation.set("image_path",image);
        var args=object().put("p_user_id",actor.id()); args.set("p_donation",donation);
        JsonNode result;
        try { result=db.rpc("create_food_donation",args); } catch(SupabaseException e) { throw new ApiException(400,e.getMessage()); }
        push.forDonation(string(result.get("id")));
        return new Donation(result);
    }
    public Donations list(Actor actor,String lat,String lng,String radius) {
        db.expire();
        if("donor".equals(actor.role())) {
            try { return new Donations(db.select("food_donations",query("select","*","donor_id","eq."+actor.id(),"order","created_at.desc"))); }
            catch(SupabaseException e) { throw new ApiException(400,e.getMessage()); }
        }
        if(!"ngo".equals(actor.role())) throw new ApiException(403,"An NGO profile is required");
        JsonNode latitude=object().put("v",lat).get("v"),longitude=object().put("v",lng).get("v");
        double r=radius==null?5:number(object().put("v",radius).get("v"));
        check(coordinate(latitude,90)&&coordinate(longitude,180)&&Double.isFinite(r)&&r>0&&r<=100,"Valid lat, lng and radius (0-100 km) are required for NGO");
        JsonNode rows;
        try { rows=db.rpc("get_nearby_donations",object().put("p_lat",number(latitude)).put("p_lng",number(longitude)).put("p_radius_km",r)); }
        catch(SupabaseException e) { throw new ApiException(400,e.getMessage()); }
        var active=object().arrayNode();
        if(rows!=null&&rows.isArray()) for(var row:rows) { Instant expires=date(row.get("expiry_time")); if(expires!=null&&expires.isAfter(Instant.now())) active.add(row); }
        return new Donations(active);
    }
    public Detail detail(Actor actor,String id) {
        id(id,"donation"); db.expire();
        if(!actor.registered()) throw new ApiException(403,"A donor or NGO profile is required");
        var q=query("select","*,donors(organization_name,address,latitude,longitude)","id","eq."+id);
        if("donor".equals(actor.role())) q.put("donor_id","eq."+actor.id());
        JsonNode donation;
        try { donation=db.single("food_donations",q); } catch(Exception e) { throw new ApiException(404,"Donation not found"); }
        if(donation==null) throw new ApiException(404,"Donation not found");
        if("ngo".equals(actor.role())&&!java.util.Set.of("available","pending").contains(donation.path("status").asString(""))) {
            JsonNode own;
            try { own=db.single("pickup_requests",query("select","id","donation_id","eq."+string(donation.get("id")),"ngo_id","eq."+actor.id())); }
            catch(SupabaseException e) { throw new ApiException(400,e.getMessage()); }
            if(own==null) throw new ApiException(404,"Donation not found");
        }
        var rq=query("select","donor".equals(actor.role())?"*,pickups(*),ngos(ngo_name,address,latitude,longitude)":"*,pickups(*)","donation_id","eq."+id,"order","request_time.asc");
        if("ngo".equals(actor.role())) rq.put("ngo_id","eq."+actor.id());
        try { return new Detail(donation,db.select("pickup_requests",rq)); } catch(SupabaseException e) { throw new ApiException(400,e.getMessage()); }
    }
    public JsonNode expire(Actor actor,String id) {
        id(id,"donation"); actor.require("donor");
        JsonNode result=db.workflow(object().put("p_action","expire").put("p_id",id).put("p_user_id",actor.id()));
        push.forDonation(id); return result;
    }
}
