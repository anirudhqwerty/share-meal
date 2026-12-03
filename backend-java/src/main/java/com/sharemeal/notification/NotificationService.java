package com.sharemeal.notification;

import com.sharemeal.common.exception.ApiException;
import com.sharemeal.integration.supabase.*;
import com.sharemeal.security.Actor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.*;
import static com.sharemeal.common.validation.Values.*;

@Service
public class NotificationService {
    private final SupabaseGateway db;
    private final PushDeliveryService push;
    private final NotificationCursor cursor;
    public NotificationService(SupabaseGateway db,PushDeliveryService push,ObjectMapper json) { this.db=db; this.push=push; cursor=new NotificationCursor(json); }
    public record Page(JsonNode notifications,String nextCursor) { }
    public record Success(boolean success) { }
    public Page list(Actor actor,String suppliedCursor) {
        push.forUser(actor.id());
        var q=query("select","id,title,message,is_read,created_at,donation_id,request_id","user_id","eq."+actor.id(),"order","created_at.desc,id.desc","limit","50");
        if(suppliedCursor!=null&&!suppliedCursor.isEmpty()) q.put("or",cursor.filter(suppliedCursor));
        JsonNode rows;
        try { rows=db.select("notifications",q); } catch(Exception e) { throw new ApiException(500,"Could not load notifications"); }
        return new Page(rows,rows!=null&&rows.size()==50?cursor.encode(rows.get(49)):null);
    }
    public Success read(Actor actor,String id) {
        id(id,"notification"); JsonNode row;
        try { row=SupabaseGateway.maybeSingle(db.patch("notifications",query("id","eq."+id,"user_id","eq."+actor.id(),"select","id"),object().put("is_read",true),true)); }
        catch(SupabaseException e) { throw new ApiException(400,e.getMessage()); }
        if(row==null) throw new ApiException(404,"Notification not found");
        return new Success(true);
    }
    public Success readAll(Actor actor) {
        try { db.patch("notifications",query("user_id","eq."+actor.id(),"is_read","eq.false"),object().put("is_read",true),false); }
        catch(SupabaseException e) { throw new ApiException(400,e.getMessage()); }
        return new Success(true);
    }
}
