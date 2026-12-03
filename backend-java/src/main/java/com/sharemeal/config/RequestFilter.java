package com.sharemeal.config;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;
import org.slf4j.*;
import tools.jackson.databind.ObjectMapper;
import java.io.*;
import java.util.*;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE+10)
public class RequestFilter extends OncePerRequestFilter {
    private static final int MAX_BODY=10*1024*1024;
    private final ObjectMapper json;
    public RequestFilter(ObjectMapper json) { this.json=json; }
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws ServletException,IOException {
        String supplied=req.getHeader("X-Request-ID");
        String requestId=supplied!=null&&supplied.matches("[a-zA-Z0-9._-]{1,64}")?supplied:UUID.randomUUID().toString();
        res.setHeader("X-Request-ID",requestId); MDC.put("requestId",requestId); long start=System.nanoTime();
        try {
            String type=req.getContentType();
            if(type!=null && type.toLowerCase(Locale.ROOT).split(";")[0].trim().equals("application/json")) {
                if(req.getContentLengthLong()>MAX_BODY) { error(res,413,"Request body is too large"); return; }
                byte[] bytes=req.getInputStream().readNBytes(MAX_BODY+1);
                if(bytes.length>MAX_BODY) { error(res,413,"Request body is too large"); return; }
                if(bytes.length>0) {
                    tools.jackson.databind.JsonNode body;
                    try { body=json.reader().with(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(bytes); }
                    catch(Exception e) { error(res,400,"Invalid JSON body"); return; }
                    if(body==null) { error(res,400,"Invalid JSON body"); return; }
                    if(Set.of("POST","PATCH","PUT").contains(req.getMethod())&&!body.isObject()) { error(res,400,"A JSON object body is required"); return; }
                }
                chain.doFilter(new BufferedRequest(req,bytes),res);
            } else if(Set.of("POST","PATCH","PUT").contains(req.getMethod())) {
                chain.doFilter(new BufferedRequest(req,new byte[0]),res);
            } else chain.doFilter(req,res);
        } finally {
            LoggerFactory.getLogger(getClass()).info("http_request method={} status={} duration_ms={}",req.getMethod(),res.getStatus(),(System.nanoTime()-start)/1_000_000);
            MDC.remove("requestId");
        }
    }
    private void error(HttpServletResponse res,int status,String message) throws IOException {
        res.setStatus(status); res.setContentType("application/json"); json.writeValue(res.getOutputStream(),Map.of("error",message));
    }
    private static class BufferedRequest extends HttpServletRequestWrapper {
        private final byte[] body;
        BufferedRequest(HttpServletRequest req,byte[] body) { super(req); this.body=body; }
        @Override public int getContentLength() { return body.length; }
        @Override public long getContentLengthLong() { return body.length; }
        @Override public ServletInputStream getInputStream() {
            var in=new ByteArrayInputStream(body);
            return new ServletInputStream() {
                public int read() { return in.read(); }
                public boolean isFinished() { return in.available()==0; }
                public boolean isReady() { return true; }
                public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
            };
        }
        @Override public BufferedReader getReader() { return new BufferedReader(new InputStreamReader(getInputStream(),java.nio.charset.StandardCharsets.UTF_8)); }
    }
}
