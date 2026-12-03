package com.sharemeal.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.security.*;
import org.springframework.context.annotation.*;

@Configuration
public class OpenApiConfig {
    @Bean OpenAPI shareMealApi() {
        return new OpenAPI().info(new Info().title("Share Meal API").version("1.0.0")
            .description("Compatibility API backed by existing Supabase workflows. GET /api/health is public; domain operations require a Supabase access token."))
            .components(new Components().addSecuritySchemes("supabaseBearer",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer")))
            .addSecurityItem(new SecurityRequirement().addList("supabaseBearer"));
    }
}
