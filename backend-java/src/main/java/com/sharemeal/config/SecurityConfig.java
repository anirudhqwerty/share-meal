package com.sharemeal.config;

import com.sharemeal.integration.supabase.SupabaseGateway;
import com.sharemeal.security.BearerFilter;
import tools.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.*;
import java.util.List;

@Configuration
public class SecurityConfig {
    @Bean SecurityFilterChain apiSecurity(HttpSecurity http,SupabaseGateway db,ObjectMapper json) throws Exception {
        return http.csrf(csrf->csrf.disable()).cors(cors->cors.configurationSource(cors()))
            .sessionManagement(session->session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(cache->cache.disable()).formLogin(login->login.disable()).httpBasic(basic->basic.disable())
            .logout(logout->logout.disable()).authorizeHttpRequests(auth->auth.anyRequest().permitAll())
            .addFilterBefore(new BearerFilter(db,json),UsernamePasswordAuthenticationFilter.class).build();
    }
    private CorsConfigurationSource cors() {
        var config=new CorsConfiguration(); config.setAllowedOrigins(List.of("*"));
        config.setAllowedMethods(List.of("GET","HEAD","POST","PATCH","PUT","DELETE","OPTIONS"));
        config.setAllowedHeaders(List.of("*")); config.setExposedHeaders(List.of("X-Request-ID")); config.setAllowCredentials(false);
        var source=new UrlBasedCorsConfigurationSource(); source.registerCorsConfiguration("/**",config); return source;
    }
}
