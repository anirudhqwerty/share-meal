package com.sharemeal.account;

import com.sharemeal.common.exception.ApiException;
import com.sharemeal.common.validation.Values;
import com.sharemeal.integration.supabase.*;
import com.sharemeal.security.Actor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import static com.sharemeal.common.validation.Values.*;

@Service
public class AccountService {
    private final SupabaseGateway db;
    public AccountService(SupabaseGateway db) { this.db=db; }
    public record Registration(boolean success,String userId,String role) { }
    public record Account(JsonNode user,JsonNode profile,boolean registrationComplete) { }
    public record Profile(JsonNode profile) { }
    public record Success(boolean success) { }

    public Registration register(Actor actor,ObjectNode body) {
        String role=string(body.get("role"));
        check("donor".equals(role)||"ngo".equals(role),"Role must be donor or ngo");
        JsonNode org=body.get("organizationData");
        check(org!=null && org.isObject(),"organizationData is required");
        JsonNode existing;
        try { existing=db.single("app_users",query("select","role","id","eq."+actor.id())); }
        catch(SupabaseException e) { throw new ApiException(400,e.getMessage()); }
        if(existing!=null && !role.equals(string(existing.get("role")))) throw new ApiException(409,"An account cannot change its registered role");
        check(text(org.get("address"),2000)&&coordinate(org.get("latitude"),90)&&coordinate(org.get("longitude"),180),"A valid address and map location are required");
        JsonNode phone=body.get("phone");
        check(!present(phone)||(phone.isString()&&phone.asString().length()<=20),"Phone number must be at most 20 characters");
        ObjectNode profile=((ObjectNode)org).deepCopy();
        profile.put("latitude",number(org.get("latitude"))); profile.put("longitude",number(org.get("longitude")));
        if(role.equals("donor")) check(text(org.get("organization_name"),255),"Organization name is required");
        else {
            check(text(org.get("ngo_name"),255),"NGO name is required");
            check(text(org.get("registration_number"),100),"Registration number is required");
            double radius=org.has("notification_radius_km")?number(org.get("notification_radius_km")):5;
            check(Double.isFinite(radius)&&radius==Math.rint(radius)&&radius>=1&&radius<=100,"Notification radius must be between 1 and 100 km");
            profile.put("notification_radius_km",(int)radius);
        }
        ObjectNode args=object().put("p_user_id",actor.id()).put("p_email",actor.email()).put("p_role",role)
            .put("p_phone",truthy(phone)?string(phone):null);
        args.set("p_profile",profile);
        try { db.rpc("register_food_profile",args); } catch(SupabaseException e) { throw e.workflow(); }
        return new Registration(true,actor.id(),role);
    }
    public Account me(Actor actor) {
        JsonNode user;
        try { user=db.single("app_users",query("select","*","id","eq."+actor.id())); }
        catch(Exception e) { throw new ApiException(500,"Could not load account profile"); }
        if(user==null) throw new ApiException(404,"Profile not created yet");
        JsonNode profile=null;
        String role=string(user.get("role"));
        try { if("donor".equals(role)||"ngo".equals(role)) profile=db.single(role.equals("donor")?"donors":"ngos",query("select","*","user_id","eq."+actor.id())); }
        catch(Exception e) { throw new ApiException(500,"Could not load organization profile"); }
        return new Account(user,profile,profile!=null);
    }
    public Profile preferences(Actor actor,ObjectNode body) {
        actor.require("ngo"); JsonNode radius=body.get("notification_radius_km");
        check(radius!=null&&radius.isNumber()&&number(radius)==Math.rint(number(radius))&&number(radius)>=1&&number(radius)<=100,"Radius must be a whole number from 1 to 100 km");
        JsonNode profile;
        try { profile=SupabaseGateway.maybeSingle(db.patch("ngos",query("user_id","eq."+actor.id(),"select","*"),object().set("notification_radius_km",radius),true)); }
        catch(Exception e) { throw new ApiException(500,"Could not save your radius. Please try again."); }
        if(profile==null) throw new ApiException(404,"Complete your NGO profile first");
        return new Profile(profile);
    }
    public Success pushToken(Actor actor,ObjectNode body) {
        JsonNode supplied=body.get("expo_push_token");
        String token=string(supplied);
        check(supplied!=null && (supplied.isNull() || (supplied.isString()&&(token.isEmpty()||Values.pushToken(token)))),"A valid Expo push token or null is required");
        if(token!=null&&token.isEmpty()) token=null;
        JsonNode result;
        try { result=SupabaseGateway.maybeSingle(db.patch("app_users",query("id","eq."+actor.id(),"select","id"),object().put("expo_push_token",token),true)); }
        catch(SupabaseException e) { throw new ApiException(400,e.getMessage()); }
        if(result==null) throw new ApiException(404,"Profile not created yet");
        return new Success(true);
    }
}
