package com.sharemeal.common.validation;

import com.sharemeal.common.exception.ApiException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class Values {
    private static final ObjectMapper JSON = new ObjectMapper();
    private Values() { }
    public static ObjectNode object() { return JSON.createObjectNode(); }
    public static ObjectNode body(JsonNode body) {
        if (body == null) return object();
        if (!body.isObject()) throw new ApiException(400, "A JSON object body is required");
        return (ObjectNode) body;
    }
    public static boolean text(JsonNode n, int max) {
        return n != null && n.isString() && !n.asString().trim().isEmpty() && n.asString().trim().length() <= max;
    }
    public static String string(JsonNode n) { return n == null || n.isNull() ? null : n.asString(); }
    public static boolean present(JsonNode n) { return n != null && !n.isNull(); }
    public static boolean truthy(JsonNode n) {
        return present(n) && !(n.isBoolean() && !n.asBoolean()) && !(n.isNumber() && n.asDouble() == 0)
            && !(n.isString() && n.asString().isEmpty());
    }
    public static boolean coordinate(JsonNode n, int limit) {
        return n != null && (n.isNumber() || (n.isString() && !n.asString().isBlank()))
            && Double.isFinite(number(n)) && Math.abs(number(n)) <= limit;
    }
    public static double number(JsonNode n) {
        if (n == null) return Double.NaN;
        if (n.isNull()) return 0;
        if (n.isBoolean()) return n.asBoolean() ? 1 : 0;
        if (n.isNumber()) return n.asDouble();
        if (n.isString()) {
            String s = n.asString().trim();
            if (s.isEmpty()) return 0;
            try {
                if (s.matches("(?i)0[xbo].*")) return Long.parseLong(s.substring(2), switch (s.charAt(1)) { case 'x','X' -> 16; case 'b','B' -> 2; default -> 8; });
                return Double.parseDouble(s);
            } catch (Exception e) { return Double.NaN; }
        }
        if (n.isArray()) {
            if (n.isEmpty()) return 0;
            if (n.size() == 1) return number(n.get(0));
        }
        return Double.NaN;
    }
    public static boolean uuid(String id) { return id != null && id.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"); }
    public static void id(String id, String kind) { check(uuid(id), "Invalid " + kind + " ID"); }
    public static void check(boolean condition, String message) { if (!condition) throw new ApiException(400, message); }
    public static Instant date(JsonNode n) {
        if (n == null || !n.isString() || n.asString().isBlank()) return null;
        String s = n.asString().trim();
        try { return OffsetDateTime.parse(s).toInstant(); } catch (Exception ignored) { }
        try { return LocalDateTime.parse(s).toInstant(ZoneOffset.UTC); } catch (Exception ignored) { }
        try { return LocalDate.parse(s).atStartOfDay().toInstant(ZoneOffset.UTC); } catch (Exception ignored) { }
        try { return ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant(); } catch (Exception ignored) { return null; }
    }
    public static String iso(Instant instant) { return new java.time.format.DateTimeFormatterBuilder().appendInstant(3).toFormatter().format(instant); }
    public static boolean pushToken(String s) { return s != null && s.matches("^(ExponentPushToken|ExpoPushToken)\\[[^\\]]+\\]$"); }
    public static LinkedHashMap<String,String> query(String... pairs) {
        LinkedHashMap<String,String> q = new LinkedHashMap<>();
        for (int i=0;i<pairs.length;i+=2) q.put(pairs[i], pairs[i+1]);
        return q;
    }
}
