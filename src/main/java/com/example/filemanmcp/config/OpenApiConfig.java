package com.example.filemanmcp.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI document metadata for the REST surface (Swagger UI at {@code /swagger-ui.html}).
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    public OpenAPI filemanOpenApi(LogsProperties logsProperties) {
        return new OpenAPI().info(new Info().title("Fileman MCP")
                .version("0.0.1")
                .description("""
                        Read-only VM introspection agent.
                        
                        Every operation is also exposed as an MCP tool over Streamable-HTTP at `/mcp`; \
                        this REST API exists so the same functionality can be exercised with curl or Swagger UI.
                        
                        Log access is confined to the configured log root (`fileman.logs.directory`, \
                        currently `%s`). Paths that escape it are rejected.
                        """.formatted(logsProperties.getDirectory().toAbsolutePath().normalize()))
                .license(new License().name("MIT")));
    }

}
