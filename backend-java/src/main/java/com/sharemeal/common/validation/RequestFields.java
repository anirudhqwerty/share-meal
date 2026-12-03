package com.sharemeal.common.validation;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

public final class RequestFields {
    private RequestFields() { }
    public static ObjectNode of(Object... pairs) {
        ObjectNode body=Values.object();
        for(int i=0;i<pairs.length;i+=2) if(pairs[i+1]!=null) body.set((String)pairs[i],(JsonNode)pairs[i+1]);
        return body;
    }
}
