package com.sharemeal.security;

import com.sharemeal.common.exception.ApiException;

public record Actor(String id, String email, String role) {
    public void require(String expected) {
        if (!expected.equals(role)) throw new ApiException(403, expected.equals("donor") ? "Donors only" : "NGOs only");
    }
    public boolean registered() { return "donor".equals(role) || "ngo".equals(role); }
}
