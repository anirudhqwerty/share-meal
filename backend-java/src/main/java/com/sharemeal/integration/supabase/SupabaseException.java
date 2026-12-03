package com.sharemeal.integration.supabase;

import com.sharemeal.common.exception.ApiException;
import java.util.Map;

public class SupabaseException extends RuntimeException {
    private final String code;
    private final int httpStatus;
    public SupabaseException(int httpStatus, String code, String message) {
        super(message); this.code = code; this.httpStatus = httpStatus;
    }
    public String code() { return code; }
    public int httpStatus() { return httpStatus; }
    public ApiException workflow() {
        int status = Map.of("P0002",404,"42501",403,"23505",409,"23514",409,"22023",400).getOrDefault(code,500);
        return new ApiException(status, status == 500 ? "Could not save this change. Please try again." : getMessage());
    }
}
