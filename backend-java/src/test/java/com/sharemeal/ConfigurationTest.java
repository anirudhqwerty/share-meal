package com.sharemeal;

import com.sharemeal.config.SupabaseProperties;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConfigurationTest {
    @Test void startupConfigurationRequiresSecretsAndSafeOrigin() {
        try(var factory=Validation.buildDefaultValidatorFactory()) {
            var validator=factory.getValidator();
            assertFalse(validator.validate(new SupabaseProperties("","")).isEmpty());
            for(String url:new String[]{"http://external.test","https://user:password@external.test","https://project.supabase.co/rest/v1","https://project.supabase.co?secret=value","not-url"}) {
                assertFalse(validator.validate(new SupabaseProperties(url,"key")).isEmpty(),url);
            }
            assertTrue(validator.validate(new SupabaseProperties("https://project.supabase.co","key")).isEmpty());
            assertTrue(validator.validate(new SupabaseProperties("http://127.0.0.1:1234","key")).isEmpty());
            assertFalse(new SupabaseProperties("https://project.supabase.co","private-value").toString().contains("private-value"));
        }
    }
}
