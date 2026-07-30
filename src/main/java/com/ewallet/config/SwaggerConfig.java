package com.ewallet.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerConfig {
    
    @Bean
    public OpenAPI eWalletOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("E-Wallet API")
                        .description("Secure Digital Wallet Backend API")
                        .version("v1.0")
                        .contact(new Contact()
                                .name("E-Wallet Team")
                                .email("admin@ewallet.com")));
    }
    
}
