package com.sharemeal;

import com.sharemeal.config.SupabaseProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication(exclude=org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration.class)
@EnableConfigurationProperties(SupabaseProperties.class)
public class ShareMealApplication {
    public static void main(String[] args) {
        SpringApplication.run(ShareMealApplication.class, args);
    }
}
