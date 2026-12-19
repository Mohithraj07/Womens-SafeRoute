package com.saferoute.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true", matchIfMissing = true)
public class OpenApiConfig {

    @Bean
    public OpenAPI safeRouteOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Women's SafeRoute API")
                        .description("Intelligent Personal Safety and Emergency Response Network REST API")
                        .version("v1")
                        .license(new License().name("Proprietary")));
    }
}
