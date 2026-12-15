package com.owlinsight.owlinsight_java_language_service.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenAPIConfig {
    @Bean
    public OpenAPI javaAnalysisServiceAPI() {
        return new OpenAPI().info(new Info()
                .title("Java Analysis Service API")
                .description("OwlInsight Java Analysis Service: detects Java syntax errors with javac and explains "
                        + "and corrects them with a language model grounded in the official Java documentation")
                .version("1.0")
                .license(new License().name("Apache 2.0")));
    }
}
